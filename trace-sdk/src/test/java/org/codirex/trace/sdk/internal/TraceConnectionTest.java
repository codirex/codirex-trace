package org.codirex.trace.sdk.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.codirex.trace.sdk.model.LogEntry;
import org.codirex.trace.sdk.protocol.Protocol;
import org.json.JSONObject;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** The link to the viewer, run against a fake viewer (a plain server socket on localhost). */
public class TraceConnectionTest {

    private static final String LOOPBACK = "127.0.0.1";

    private static LogEntry log(String message) {
        return new LogEntry(1L, 1, 1, LogEntry.INFO, "T", message);
    }

    private static TraceConnection connectTo(int port, TraceConnection.TokenSource tokens, Runnable wakeViewer) {
        return new TraceConnection(tokens, wakeViewer, LOOPBACK, port, "com.example.app", 42, "9.9.9");
    }

    private static ServerSocket serverOn(int port) throws IOException {
        ServerSocket server = new ServerSocket();
        server.setReuseAddress(true);
        server.bind(new InetSocketAddress(InetAddress.getByName(LOOPBACK), port));
        server.setSoTimeout(8_000);
        return server;
    }

    private static BufferedReader readerOf(Socket socket) throws IOException {
        socket.setSoTimeout(8_000);
        return new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
    }

    @Test(timeout = 30_000)
    public void sendsHelloWithTheTokenThenTheBufferedLogsInOrder() throws Exception {
        try (ServerSocket server = serverOn(0)) {
            TraceConnection connection = connectTo(server.getLocalPort(), () -> "tok", () -> {});
            connection.offer(log("one"));
            connection.offer(log("two"));
            connection.start();

            try (Socket socket = server.accept()) {
                BufferedReader in = readerOf(socket);
                JSONObject hello = new JSONObject(in.readLine());
                assertEquals(Protocol.TYPE_HELLO, hello.getString("type"));
                assertEquals(Protocol.VERSION, hello.getInt("protocol"));
                assertEquals("com.example.app", hello.getString("package"));
                assertEquals(42, hello.getInt("pid"));
                assertEquals("9.9.9", hello.getString("sdk"));
                assertEquals("tok", hello.getString("token"));

                assertEquals("one", new JSONObject(in.readLine()).getString("msg"));
                assertEquals("two", new JSONObject(in.readLine()).getString("msg"));
            } finally {
                connection.stop();
            }
        }
    }

    @Test(timeout = 60_000)
    public void keepsOnlyTheNewestFramesWhileTheViewerIsAway() throws Exception {
        int port;
        try (ServerSocket probe = new ServerSocket(0)) {
            port = probe.getLocalPort(); // closed again straight away: nothing listens on it
        }
        TraceConnection connection = connectTo(port, () -> "tok", () -> {});
        connection.start();
        for (int i = 0; i < 5_100; i++) connection.offer(log("m" + i)); // the buffer holds 5,000

        try (ServerSocket server = serverOn(port)) { // the viewer comes up
            try (Socket socket = server.accept()) {
                BufferedReader in = readerOf(socket);
                in.readLine(); // hello

                List<String> received = new ArrayList<>();
                for (int i = 0; i < 5_000; i++) received.add(new JSONObject(in.readLine()).getString("msg"));

                assertEquals("the oldest 100 were dropped", "m100", received.get(0));
                assertEquals("m5099", received.get(4_999));
            }
        } finally {
            connection.stop();
        }
    }

    @Test(timeout = 60_000)
    public void reconnectsWhenTheViewerDropsTheConnection() throws Exception {
        try (ServerSocket server = serverOn(0)) {
            TraceConnection connection = connectTo(server.getLocalPort(), () -> "tok", () -> {});
            connection.start();

            Socket first = server.accept();
            readerOf(first).readLine(); // hello
            first.close();

            // The SDK only notices a dead link when it writes, so keep giving it something to send.
            server.setSoTimeout(200);
            Socket second = null;
            for (int i = 0; i < 100 && second == null; i++) {
                connection.offer(log("probe" + i));
                try {
                    second = server.accept();
                } catch (SocketTimeoutException retry) {
                    // not yet
                }
            }
            try {
                assertNotNull("the SDK should have reconnected", second);
                JSONObject hello = new JSONObject(readerOf(second).readLine());
                assertEquals(Protocol.TYPE_HELLO, hello.getString("type"));
            } finally {
                if (second != null) second.close();
                connection.stop();
            }
        }
    }

    @Test(timeout = 30_000)
    public void waitsForATokenAndWakesTheViewerMeanwhile() throws Exception {
        AtomicInteger tokenCalls = new AtomicInteger();
        AtomicInteger wakeUps = new AtomicInteger();
        try (ServerSocket server = serverOn(0)) {
            TraceConnection connection = connectTo(server.getLocalPort(),
                    () -> tokenCalls.incrementAndGet() < 3 ? null : "late", wakeUps::incrementAndGet);
            connection.start();

            try (Socket socket = server.accept()) {
                JSONObject hello = new JSONObject(readerOf(socket).readLine());
                assertEquals("late", hello.getString("token"));
            } finally {
                connection.stop();
            }
            assertTrue("asked for a token until it got one", tokenCalls.get() >= 3);
            assertTrue("tried to wake the viewer while there was no token", wakeUps.get() >= 1);
        }
    }
}

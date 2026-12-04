package org.codirex.trace.sdk.protocol;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.codirex.trace.sdk.model.LogEntry;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

public class ProtocolTest {

    private static LogEntry roundTrip(LogEntry entry) throws JSONException {
        return Protocol.decodeLog(new JSONObject(Protocol.encodeLog(entry)));
    }

    @Test
    public void logRoundTripKeepsEveryField() throws Exception {
        LogEntry in = new LogEntry(1_760_000_000_000L, 1234, 5678, LogEntry.WARN, "Cart", "Item added");
        assertEquals(in, roundTrip(in));
    }

    @Test
    public void structuredFieldsSurviveTheRoundTrip() throws Exception {
        Map<String, String> fields = new HashMap<>();
        fields.put("sku", "A1");
        fields.put("qty", "2");
        LogEntry in = new LogEntry(5, 1, 2, LogEntry.INFO, "Cart", "Item added", fields);

        LogEntry out = roundTrip(in);

        assertEquals(fields, out.fields());
        assertEquals(in, out);
    }

    @Test
    public void aLineWithoutFieldsCarriesNoFieldsKey() {
        String frame = Protocol.encodeLog(new LogEntry(5, 1, 2, LogEntry.INFO, "T", "m"));
        assertFalse(frame.contains("fields"));
    }

    @Test
    public void newlinesAndUnicodeStayInsideOneFrame() throws Exception {
        LogEntry in = new LogEntry(5, 1, 2, LogEntry.ERROR, "T", "line one\nline two \u2603 \"quoted\"");
        String frame = Protocol.encodeLog(in);

        assertFalse("a frame is exactly one line", frame.contains("\n"));
        assertEquals(in, Protocol.decodeLog(new JSONObject(frame)));
    }

    @Test
    public void framesThatAreNotLogsDecodeToNull() throws Exception {
        JSONObject hello = new JSONObject(Protocol.encodeHello("com.example", 1, "1.0.0", "tok"));
        assertNull(Protocol.decodeLog(hello));
        assertNull(Protocol.decodeLog(new JSONObject()));
    }

    @Test
    public void missingLevelDefaultsToInfo() throws Exception {
        LogEntry e = Protocol.decodeLog(new JSONObject().put("type", "log").put("msg", "m"));
        assertNotNull(e);
        assertEquals(LogEntry.INFO, e.level());
    }

    @Test
    public void helloCarriesTheTokenAndTheProtocolVersion() throws Exception {
        JSONObject hello = new JSONObject(Protocol.encodeHello("com.example", 7, "1.2.3", "abc"));

        assertEquals(Protocol.TYPE_HELLO, hello.getString("type"));
        assertEquals(Protocol.VERSION, hello.getInt("protocol"));
        assertEquals("com.example", hello.getString("package"));
        assertEquals(7, hello.getInt("pid"));
        assertEquals("1.2.3", hello.getString("sdk"));
        assertEquals("abc", hello.getString("token"));
    }

    @Test
    public void helloWithoutATokenSendsAnEmptyOne() throws Exception {
        JSONObject hello = new JSONObject(Protocol.encodeHello("com.example", 7, "1.2.3"));
        assertEquals("", hello.getString("token"));
    }

    @Test
    public void tooManyFieldsAreCut() throws Exception {
        JSONObject fields = new JSONObject();
        for (int i = 0; i < 40; i++) fields.put("k" + i, "v");
        JSONObject frame = new JSONObject().put("type", "log").put("msg", "m").put("fields", fields);

        assertEquals(32, Protocol.decodeLog(frame).fields().size());
    }

    @Test
    public void oversizedKeysAndValuesAreClipped() throws Exception {
        String key = "k".repeat(100);
        String value = "v".repeat(5_000);
        JSONObject frame = new JSONObject().put("type", "log").put("msg", "m")
                .put("fields", new JSONObject().put(key, value));

        Map<String, String> fields = Protocol.decodeLog(frame).fields();

        assertEquals(1, fields.size());
        Map.Entry<String, String> only = fields.entrySet().iterator().next();
        assertEquals(64, only.getKey().length());
        assertEquals(2_048, only.getValue().length());
        assertTrue(key.startsWith(only.getKey()));
    }
}

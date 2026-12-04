package org.codirex.trace.viewer.store;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class FieldsJsonTest {

    @Test
    public void noFieldsMeansNoJson() {
        assertNull(FieldsJson.encode(Collections.emptyMap()));
    }

    @Test
    public void fieldsComeBackAsTheyWentIn() {
        Map<String, String> fields = new HashMap<>();
        fields.put("sku", "A1");
        fields.put("note", "with \"quotes\" and \u2603");

        assertEquals(fields, FieldsJson.decode(FieldsJson.encode(fields)));
    }

    @Test
    public void unreadableInputGivesNoFields() {
        assertTrue(FieldsJson.decode(null).isEmpty());
        assertTrue(FieldsJson.decode("").isEmpty());
        assertTrue(FieldsJson.decode("not json").isEmpty());
    }
}

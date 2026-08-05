package com.example.webboard.content.httpserver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * JsonUtilTest — exercises the hand-rolled JSON helpers in {@link JsonUtil}.
 *
 * <p>JsonUtil contains a custom JSON quote-escaper and four field extractors that power the
 * dashboard's network member / board content API. These are controlled-input parsers (not a
 * general JSON library), but they handle escapes, unicode, nested strings inside arrays, and
 * defensive null-input paths — exactly the kind of code that bit-rots silently without tests.
 *
 * <p>What this guards against:
 * <ul>
 *   <li>Null-string quote returning literal "null" vs crashing</li>
 *   <li>Control characters (0x00–0x1F) producing valid \\uXXXX escapes</li>
 *   <li>JSON with unicode escapes (\\u00e9) round-tripping correctly through extractStringField</li>
 *   <li>Malformed JSON (unterminated string, unexpected char before colon) returning null / empty
 *       list instead of throwing</li>
 *   <li>extractObjectArrayField correctly handling nested "}" inside string literals</li>
 *   <li>extractIntField accepting signs (+/-) and rejecting non-numeric garbage</li>
 * </ul>
 */
class JsonUtilTest {

    // ================================================================
    // quote(String) — string escaping
    // ================================================================

    @Nested
    class Quote {

        @Test
        void nullSerializesAsJsonNullLiteral() {
            assertEquals("null", JsonUtil.quote(null));
        }

        @Test
        void emptyStringRoundTrips() {
            assertEquals("\"\"", JsonUtil.quote(""));
        }

        @Test
        void plainStringNoEscapesNeeded() {
            assertEquals("\"hello world\"", JsonUtil.quote("hello world"));
        }

        @Test
        void doubleQuoteEscaped() {
            assertEquals("\"he said \\\"hi\\\"\"", JsonUtil.quote("he said \"hi\""));
        }

        @Test
        void backslashEscaped() {
            assertEquals("\"path\\\\to\\\\file\"", JsonUtil.quote("path\\to\\file"));
        }

        @Test
        void newlinesCarriageReturnsAndTabsEscaped() {
            assertEquals("\"a\\nb\\rc\\td\"", JsonUtil.quote("a\nb\rc\td"));
        }

        @Test
        void controlCharsBelow0x20UseUnicodeEscape() {
            char[] controls = {0x00, 0x01, 0x10, 0x19, 0x1F};
            for (char c : controls) {
                String input = "X" + c + "Y";
                String result = JsonUtil.quote(input);
                assertTrue(result.contains("\\u"),
                        "control char 0x" + Integer.toHexString(c) + " should be \\u escaped, got: " + result);
            }
        }

        @Test
        void highUnicodeBMPCharactersPassThrough() {
            String input = "café 日本語 😃";
            String result = JsonUtil.quote(input);
            assertTrue(result.startsWith("\""));
            assertTrue(result.endsWith("\""));
            assertTrue(result.contains("café"));
            assertTrue(result.contains("日本語"));
            assertTrue(result.contains("😃"));
        }
    }

    // ================================================================
    // extractStringField — single string field
    // ================================================================

    @Nested
    class ExtractStringField {

        @Test
        void nullJsonReturnsNull() {
            assertNull(JsonUtil.extractStringField(null, "name"));
        }

        @Test
        void missingFieldReturnsNull() {
            assertNull(JsonUtil.extractStringField("{\"other\":\"x\"}", "name"));
        }

        @Test
        void emptyStringValueReturnsEmptyNotNull() {
            assertEquals("", JsonUtil.extractStringField("{\"name\":\"\"}", "name"));
        }

        @Test
        void simpleStringExtracted() {
            assertEquals("Factory",
                    JsonUtil.extractStringField("{\"displayName\":\"Factory\"}", "displayName"));
        }

        @Test
        void whitespaceAroundColonIgnored() {
            assertEquals("Tower",
                    JsonUtil.extractStringField("{\"name\" : \"Tower\"}", "name"));
        }

        @Test
        void escapedQuoteInStringUnescaped() {
            assertEquals("say \"hello\"",
                    JsonUtil.extractStringField("{\"text\":\"say \\\"hello\\\"\"}", "text"));
        }

        @Test
        void unicodeEscapeDecoded() {
            assertEquals("café",
                    JsonUtil.extractStringField("{\"label\":\"caf\\\u00e9\"}", "label"));
        }

        @Test
        void unterminatedStringReturnsNull() {
            assertNull(JsonUtil.extractStringField("{\"name\":\"hello", "name"));
        }

        @Test
        void nonStringValueReturnsNull() {
            assertNull(JsonUtil.extractStringField("{\"name\":42}", "name"));
        }

        @Test
        void unexpectedCharBeforeColonReturnsNull() {
            assertNull(JsonUtil.extractStringField("{\"name\"X\"val\"}", "name"));
        }

        @Test
        void forwardSlashEscapeUnescaped() {
            assertEquals("a/b",
                    JsonUtil.extractStringField("{\"p\":\"a\\/b\"}", "p"));
        }
    }

    // ================================================================
    // extractStringArrayField — string array
    // ================================================================

    @Nested
    class ExtractStringArrayField {

        @Test
        void nullJsonReturnsEmptyList() {
            assertTrue(JsonUtil.extractStringArrayField(null, "tags").isEmpty());
        }

        @Test
        void missingFieldReturnsEmptyList() {
            assertTrue(JsonUtil.extractStringArrayField("{\"x\":1}", "tags").isEmpty());
        }

        @Test
        void emptyArrayReturnsEmptyList() {
            assertTrue(JsonUtil.extractStringArrayField("{\"tags\":[]}", "tags").isEmpty());
        }

        @Test
        void singleElementArray() {
            List<String> result = JsonUtil.extractStringArrayField("{\"tags\":[\"iron\"]}", "tags");
            assertEquals(1, result.size());
            assertEquals("iron", result.get(0));
        }

        @Test
        void multipleElementsArray() {
            List<String> result = JsonUtil.extractStringArrayField(
                    "{\"tags\":[\"a\",\"b\",\"c\"]}", "tags");
            assertEquals(List.of("a", "b", "c"), result);
        }

        @Test
        void elementsWithWhitespace() {
            List<String> result = JsonUtil.extractStringArrayField(
                    "{\"tags\": [ \"x\" , \"y\" ] }", "tags");
            assertEquals(List.of("x", "y"), result);
        }

        @Test
        void elementsWithEscapes() {
            List<String> result = JsonUtil.extractStringArrayField(
                    "{\"items\":[\"mc\\:iron_ingot\",\"mc\\:gold_ingot\"]}", "items");
            assertEquals(2, result.size());
            assertEquals("mc:iron_ingot", result.get(0));
            assertEquals("mc:gold_ingot", result.get(1));
        }

        @Test
        void nonArrayValueReturnsEmpty() {
            assertTrue(JsonUtil.extractStringArrayField("{\"tags\":\"not-an-array\"}", "tags").isEmpty());
        }

        @Test
        void malformedReturnsEmpty() {
            assertTrue(JsonUtil.extractStringArrayField("{\"tags\":[unclosed}", "tags").isEmpty());
        }
    }

    // ================================================================
    // extractIntField — integer
    // ================================================================

    @Nested
    class ExtractIntField {

        @Test
        void nullJsonReturnsDefault() {
            assertEquals(-1, JsonUtil.extractIntField(null, "lineIndex", -1));
        }

        @Test
        void missingFieldReturnsDefault() {
            assertEquals(42, JsonUtil.extractIntField("{\"other\":1}", "lineIndex", 42));
        }

        @Test
        void positiveInt() {
            assertEquals(3, JsonUtil.extractIntField("{\"lineIndex\":3}", "lineIndex", -1));
        }

        @Test
        void negativeInt() {
            assertEquals(-5, JsonUtil.extractIntField("{\"offset\":-5}", "offset", 0));
        }

        @Test
        void explicitPlusSign() {
            assertEquals(7, JsonUtil.extractIntField("{\"v\":+7}", "v", 0));
        }

        @Test
        void zero() {
            assertEquals(0, JsonUtil.extractIntField("{\"count\":0}", "count", -1));
        }

        @Test
        void nonNumericReturnsDefault() {
            assertEquals(99, JsonUtil.extractIntField("{\"lineIndex\":\"abc\"}", "lineIndex", 99));
        }

        @Test
        void floatValueReturnsDefault() {
            assertEquals(99, JsonUtil.extractIntField("{\"lineIndex\":3.14}", "lineIndex", 99));
        }
    }

    // ================================================================
    // extractObjectArrayField — array of objects (nested)
    // ================================================================

    @Nested
    class ExtractObjectArrayField {

        @Test
        void nullJsonReturnsEmpty() {
            assertTrue(JsonUtil.extractObjectArrayField(null, "members").isEmpty());
        }

        @Test
        void missingFieldReturnsEmpty() {
            assertTrue(JsonUtil.extractObjectArrayField("{\"x\":1}", "members").isEmpty());
        }

        @Test
        void emptyArrayReturnsEmpty() {
            assertTrue(JsonUtil.extractObjectArrayField("{\"members\":[]}", "members").isEmpty());
        }

        @Test
        void singleObjectExtractedRaw() {
            List<String> result = JsonUtil.extractObjectArrayField(
                    "{\"members\":[{\"boardName\":\"A\",\"role\":\"host\"}]}", "members");
            assertEquals(1, result.size());
            assertTrue(result.get(0).contains("\"boardName\":\"A\""));
            assertTrue(result.get(0).contains("\"role\":\"host\""));
        }

        @Test
        void multipleObjectsExtracted() {
            List<String> result = JsonUtil.extractObjectArrayField(
                    "{\"members\":[{\"id\":1},{\"id\":2},{\"id\":3}]}", "members");
            assertEquals(3, result.size());
        }

        @Test
        void nestedStringWithClosingBraceInside() {
            // The string "foo}bar" contains a literal '}' which must NOT terminate the object.
            List<String> result = JsonUtil.extractObjectArrayField(
                    "{\"arr\":[{\"k\":\"foo}bar\"}]}", "arr");
            assertEquals(1, result.size());
            assertTrue(result.get(0).contains("foo}bar"));
        }

        @Test
        void nestedObjectDepthHandled() {
            // {"a":{"b":{}}} — inner braces must not cause premature termination.
            List<String> result = JsonUtil.extractObjectArrayField(
                    "{\"arr\":[{\"outer\":{\"inner\":{}}}]}", "arr");
            assertEquals(1, result.size());
            assertTrue(result.get(0).contains("\"outer\""));
        }

        @Test
        void nonArrayValueReturnsEmpty() {
            assertTrue(JsonUtil.extractObjectArrayField("{\"members\":\"not-array\"}", "members").isEmpty());
        }

        @Test
        void malformedEmptyReturnsEmpty() {
            assertTrue(JsonUtil.extractObjectArrayField("{\"members\":", "members").isEmpty());
        }
    }
}

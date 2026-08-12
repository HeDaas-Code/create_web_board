package com.example.webboard.content.train;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * TrainJsonUtilTest — exercises the hand-rolled JSON serializers in {@link TrainJsonUtil}.
 *
 * <p>TrainJsonUtil is the train-dashboard analogue of {@code JsonUtil}: each public static
 * method builds a JSON string via {@link StringBuilder}, delegating string escaping to
 * {@code JsonUtil.quote}. There is no Jackson/Moshi on the classpath, so the tests only
 * assert via substring presence / prefix-suffix checks — the same style as the sibling
 * {@code JsonUtilTest}.
 *
 * <p>Coverage goals:
 * <ul>
 *   <li>Empty list serializers return {@code "[]"}.</li>
 *   <li>Single-item lists produce a one-element JSON array wrapped around the item.</li>
 *   <li>Multi-item lists have commas between elements but no leading/trailing comma.</li>
 *   <li>String fields pass through {@code JsonUtil.quote} (quotes, backslashes, control chars).</li>
 *   <li>Numeric fields (int, long, double, boolean) serialize bare — no surrounding quotes.</li>
 *   <li>{@code graphToJson} nests node, edge, and station arrays correctly, with each edge
 *       embedding a pair of coordinate objects.</li>
 * </ul>
 */
class TrainJsonUtilTest {

    private static TrainSnapshot snapshot(String trainId, String name, int x, int y, int z) {
        return new TrainSnapshot(trainId, name, "overworld", x, y, z,
                3.5, false, false, false, "N", null, 4, 1_000_000L);
    }

    private static TrackGraphSnapshot.TrackNodePos node(String dim, int x, int y, int z) {
        return new TrackGraphSnapshot.TrackNodePos(dim, x, y, z);
    }

    private static TrackGraphSnapshot.TrackEdgeInfo edge(TrackGraphSnapshot.TrackNodePos a,
                                                         TrackGraphSnapshot.TrackNodePos b,
                                                         double length) {
        return new TrackGraphSnapshot.TrackEdgeInfo(a, b, length);
    }

    // ================================================================
    // trainToJson / trainsToJson
    // ================================================================

    @Nested
    class TrainToJson {

        @Test
        void basicFieldsPresent() {
            String json = TrainJsonUtil.trainToJson(snapshot("t1", "Express-1", 100, 64, 200));
            assertTrue(json.startsWith("{"));
            assertTrue(json.endsWith("}"));
            assertTrue(json.contains("\"trainId\":\"t1\""));
            assertTrue(json.contains("\"name\":\"Express-1\""));
            assertTrue(json.contains("\"dimension\":\"overworld\""));
        }

        @Test
        void intFieldsUnquoted() {
            String json = TrainJsonUtil.trainToJson(snapshot("t", "n", 10, 20, 30));
            assertTrue(json.contains("\"x\":10"));
            assertTrue(json.contains("\"y\":20"));
            assertTrue(json.contains("\"z\":30"));
            assertTrue(json.contains("\"carriageCount\":4"));
        }

        @Test
        void doubleFieldUnquoted() {
            String json = TrainJsonUtil.trainToJson(
                    new TrainSnapshot("t", "n", "d", 0, 0, 0, 12.75, false, false, false,
                            null, null, 1, 0L));
            assertTrue(json.contains("\"speed\":12.75"));
        }

        @Test
        void booleanFieldsSerializeAsTrueFalse() {
            String json = TrainJsonUtil.trainToJson(
                    new TrainSnapshot("t", "n", "d", 0, 0, 0, 0.0, true, true, true,
                            null, null, 1, 0L));
            assertTrue(json.contains("\"stopped\":true"));
            assertTrue(json.contains("\"derailed\":true"));
            assertTrue(json.contains("\"navigating\":true"));
        }

        @Test
        void longFieldUnquoted() {
            String json = TrainJsonUtil.trainToJson(
                    new TrainSnapshot("t", "n", "d", 0, 0, 0, 0.0, false, false, false,
                            null, null, 1, 1_234_567_890L));
            assertTrue(json.contains("\"lastUpdatedMs\":1234567890"));
        }

        @Test
        void statusAndStaleAreComputedFields() {
            String json = TrainJsonUtil.trainToJson(
                    new TrainSnapshot("t", "n", "d", 0, 0, 0, 0.0, false, false, false,
                            null, null, 1, System.currentTimeMillis()));
            assertTrue(json.contains("\"status\":\"running\""));
            assertTrue(json.contains("\"stale\":false"));
        }

        @Test
        void statusReflectsStopped() {
            String json = TrainJsonUtil.trainToJson(
                    new TrainSnapshot("t", "n", "d", 0, 0, 0, 0.0, true, false, false,
                            null, null, 1, System.currentTimeMillis()));
            assertTrue(json.contains("\"status\":\"stopped\""));
        }

        @Test
        void statusReflectsDerailed() {
            String json = TrainJsonUtil.trainToJson(
                    new TrainSnapshot("t", "n", "d", 0, 0, 0, 0.0, false, true, false,
                            null, null, 1, System.currentTimeMillis()));
            assertTrue(json.contains("\"status\":\"derailed\""));
        }

        @Test
        void stringsWithSpecialCharsAreEscaped() {
            TrainSnapshot t = new TrainSnapshot("t\"1", "n\\ame", "d", 0, 0, 0, 0.0,
                    false, false, false, "N\"orth", "to\\town", 1, 0L);
            String json = TrainJsonUtil.trainToJson(t);
            assertTrue(json.contains("\"trainId\":\"t\\\"1\""));
            assertTrue(json.contains("\"name\":\"n\\\\ame\""));
            assertTrue(json.contains("\"heading\":\"N\\\"orth\""));
            assertTrue(json.contains("\"navigationTarget\":\"to\\\\town\""));
        }

        @Test
        void nullStringsSerializeAsJsonNullLiteral() {
            TrainSnapshot t = new TrainSnapshot("t", "n", "d", 0, 0, 0, 0.0,
                    false, false, false, null, null, 1, 0L);
            String json = TrainJsonUtil.trainToJson(t);
            assertTrue(json.contains("\"heading\":null"));
            assertTrue(json.contains("\"navigationTarget\":null"));
        }
    }

    @Nested
    class TrainsToJson {

        @Test
        void emptyListProducesEmptyArray() {
            assertEquals("[]", TrainJsonUtil.trainsToJson(List.of()));
        }

        @Test
        void singleItemProducesSingleElementArray() {
            String json = TrainJsonUtil.trainsToJson(List.of(snapshot("t1", "A", 1, 2, 3)));
            assertTrue(json.startsWith("["));
            assertTrue(json.endsWith("]"));
            assertTrue(json.contains("\"trainId\":\"t1\""));
            int opens = 0;
            int closes = 0;
            for (char c : json.toCharArray()) {
                if (c == '{') opens++;
                if (c == '}') closes++;
            }
            assertEquals(1, opens);
            assertEquals(1, closes);
        }

        @Test
        void multiItemListHasCommasBetweenElements() {
            List<TrainSnapshot> list = List.of(
                    snapshot("a", "A", 0, 0, 0),
                    snapshot("b", "B", 0, 0, 0),
                    snapshot("c", "C", 0, 0, 0));
            String json = TrainJsonUtil.trainsToJson(list);
            int opens = 0;
            int closes = 0;
            for (char c : json.toCharArray()) {
                if (c == '{') opens++;
                if (c == '}') closes++;
            }
            assertEquals(3, opens);
            assertEquals(3, closes);
            assertEquals(2, countSubstring(json, "},{"));
        }

        @Test
        void noLeadingOrTrailingComma() {
            String json = TrainJsonUtil.trainsToJson(List.of(
                    snapshot("a", "A", 0, 0, 0),
                    snapshot("b", "B", 0, 0, 0)));
            assertFalse(json.startsWith("[,"));
            assertFalse(json.endsWith(",]"));
        }
    }

    // ================================================================
    // graphToJson
    // ================================================================

    @Nested
    class GraphToJson {

        @Test
        void emptyGraphHasEmptyArrays() {
            String json = TrainJsonUtil.graphToJson(TrackGraphSnapshot.empty());
            assertTrue(json.contains("\"nodes\":[]"));
            assertTrue(json.contains("\"edges\":[]"));
            assertTrue(json.contains("\"stations\":[]"));
        }

        @Test
        void graphMetadataPreserved() {
            TrackGraphSnapshot g = new TrackGraphSnapshot("g1", List.of(), List.of(),
                    List.of(), System.currentTimeMillis());
            String json = TrainJsonUtil.graphToJson(g);
            assertTrue(json.contains("\"graphId\":\"g1\""));
            assertTrue(json.contains("\"lastUpdatedMs\":"));
            assertTrue(json.contains("\"stale\":false"));
        }

        @Test
        void nodesArrayEachHaveDimensionXYZ() {
            List<TrackGraphSnapshot.TrackNodePos> nodes = List.of(
                    node("overworld", 1, 2, 3),
                    node("nether", 10, 20, 30));
            TrackGraphSnapshot g = new TrackGraphSnapshot("g", nodes, List.of(),
                    List.of(), 0L);
            String json = TrainJsonUtil.graphToJson(g);
            assertTrue(json.contains("\"nodes\":["));
            assertTrue(json.contains("\"dimension\":\"overworld\""));
            assertTrue(json.contains("\"x\":1"));
            assertTrue(json.contains("\"y\":2"));
            assertTrue(json.contains("\"z\":3"));
            assertTrue(json.contains("\"dimension\":\"nether\""));
            assertTrue(json.contains("\"x\":10"));
        }

        @Test
        void edgesNestTwoCoordinateObjects() {
            TrackGraphSnapshot.TrackNodePos a = node("d", 0, 0, 0);
            TrackGraphSnapshot.TrackNodePos b = node("d", 5, 0, 0);
            List<TrackGraphSnapshot.TrackEdgeInfo> edges = List.of(edge(a, b, 5.5));
            TrackGraphSnapshot g = new TrackGraphSnapshot("g", List.of(), edges,
                    List.of(), 0L);
            String json = TrainJsonUtil.graphToJson(g);
            assertTrue(json.contains("\"edges\":["));
            assertTrue(json.contains("\"a\":{"));
            assertTrue(json.contains("\"b\":{"));
            assertTrue(json.contains("\"length\":5.5"));
        }

        @Test
        void stationsArrayEachHaveNameAndType() {
            List<StationInfo> stations = List.of(
                    StationInfo.station("Central", "overworld", 100, 64, 200),
                    StationInfo.signal("nether", 1, 2, 3));
            TrackGraphSnapshot g = new TrackGraphSnapshot("g", List.of(), List.of(),
                    stations, 0L);
            String json = TrainJsonUtil.graphToJson(g);
            assertTrue(json.contains("\"stations\":["));
            assertTrue(json.contains("\"name\":\"Central\""));
            assertTrue(json.contains("\"type\":\"station\""));
            assertTrue(json.contains("\"type\":\"signal\""));
            assertTrue(json.contains("\"dimension\":\"overworld\""));
            assertTrue(json.contains("\"x\":100"));
        }

        @Test
        void multiEdgeGraphHasCommasNotEdges() {
            TrackGraphSnapshot.TrackNodePos a = node("d", 0, 0, 0);
            TrackGraphSnapshot.TrackNodePos b = node("d", 1, 0, 0);
            TrackGraphSnapshot.TrackNodePos c = node("d", 2, 0, 0);
            List<TrackGraphSnapshot.TrackEdgeInfo> edges = List.of(
                    edge(a, b, 1.0), edge(b, c, 1.0));
            TrackGraphSnapshot g = new TrackGraphSnapshot("g", List.of(), edges,
                    List.of(), 0L);
            String json = TrainJsonUtil.graphToJson(g);
            int openBraces = 0;
            int edgesStart = json.indexOf("\"edges\":[");
            int edgesEnd = json.indexOf("],\"stations\"");
            String edgesSection = json.substring(edgesStart, edgesEnd);
            for (char ch : edgesSection.toCharArray()) {
                if (ch == '{') openBraces++;
            }
            // each edge has 3 '{' (edge + a + b) → 2 edges = 6
            assertEquals(6, openBraces);
        }
    }

    // ================================================================
    // categoryToJson / categoriesToJson
    // ================================================================

    @Nested
    class CategoryToJson {

        @Test
        void allFieldsPresent() {
            TrainCategory c = TrainCategory.create("c1", "Freight", 0xFF0000, TrainCategory.FREIGHT);
            String json = TrainJsonUtil.categoryToJson(c);
            assertTrue(json.contains("\"id\":\"c1\""));
            assertTrue(json.contains("\"name\":\"Freight\""));
            assertTrue(json.contains("\"color\":16711680"));
            assertTrue(json.contains("\"freightType\":\"freight\""));
        }

        @Test
        void colorIsIntNotQuoted() {
            TrainCategory c = TrainCategory.create("c", "n", 42, "other");
            String json = TrainJsonUtil.categoryToJson(c);
            assertTrue(json.contains("\"color\":42"));
        }
    }

    @Nested
    class CategoriesToJson {

        @Test
        void emptyList() {
            assertEquals("[]", TrainJsonUtil.categoriesToJson(List.of()));
        }

        @Test
        void singleItem() {
            List<TrainCategory> list = List.of(
                    TrainCategory.create("c", "n", 1, "other"));
            String json = TrainJsonUtil.categoriesToJson(list);
            assertTrue(json.startsWith("["));
            assertTrue(json.endsWith("]"));
            assertTrue(json.contains("\"id\":\"c\""));
        }

        @Test
        void multiItemCommasBetween() {
            List<TrainCategory> list = List.of(
                    TrainCategory.create("a", "A", 0, "freight"),
                    TrainCategory.create("b", "B", 1, "passenger"),
                    TrainCategory.create("c", "C", 2, "mixed"));
            String json = TrainJsonUtil.categoriesToJson(list);
            int opens = 0;
            int closes = 0;
            for (char c : json.toCharArray()) {
                if (c == '{') opens++;
                if (c == '}') closes++;
            }
            assertEquals(3, opens);
            assertEquals(3, closes);
            assertTrue(countChar(json, ',') >= 3);
        }
    }

    // ================================================================
    // lineToJson / linesToJson
    // ================================================================

    @Nested
    class LineToJson {

        @Test
        void basicFieldsPresent() {
            TrainLine l = TrainLine.create("l1", "Main", "c1", 255,
                    List.of("Alpha", "Beta"));
            String json = TrainJsonUtil.lineToJson(l);
            assertTrue(json.contains("\"id\":\"l1\""));
            assertTrue(json.contains("\"name\":\"Main\""));
            assertTrue(json.contains("\"categoryId\":\"c1\""));
            assertTrue(json.contains("\"color\":255"));
        }

        @Test
        void stationNamesArrayEmbedded() {
            TrainLine l = TrainLine.create("l", "n", "c", 0,
                    List.of("A", "B", "C"));
            String json = TrainJsonUtil.lineToJson(l);
            assertTrue(json.contains("\"stationNames\":["));
            assertTrue(json.contains("\"A\""));
            assertTrue(json.contains("\"B\""));
            assertTrue(json.contains("\"C\""));
            // commas between stations: between A-B and B-C
            int bracketStart = json.indexOf("\"stationNames\":[");
            int bracketEnd = json.indexOf("]}");
            assertEquals(2, countChar(json.substring(bracketStart, bracketEnd), ','));
        }

        @Test
        void emptyStationNamesArray() {
            TrainLine l = TrainLine.create("l", "n", "c", 0, List.of());
            String json = TrainJsonUtil.lineToJson(l);
            assertTrue(json.contains("\"stationNames\":[]"));
        }

        @Test
        void stationNamesWithSpecialCharsEscaped() {
            TrainLine l = TrainLine.create("l", "n", "c", 0,
                    List.of("Central\"Hub", "North\\Gate"));
            String json = TrainJsonUtil.lineToJson(l);
            assertTrue(json.contains("\"Central\\\"Hub\""));
            assertTrue(json.contains("\"North\\\\Gate\""));
        }
    }

    @Nested
    class LinesToJson {

        @Test
        void emptyList() {
            assertEquals("[]", TrainJsonUtil.linesToJson(List.of()));
        }

        @Test
        void multiItemHasProperCommas() {
            List<TrainLine> list = List.of(
                    TrainLine.create("a", "A", "c", 1, List.of()),
                    TrainLine.create("b", "B", "c", 2, List.of("X")));
            String json = TrainJsonUtil.linesToJson(list);
            assertFalse(json.startsWith("[,"));
            assertFalse(json.endsWith(",]"));
            int opens = 0;
            int closes = 0;
            for (char c : json.toCharArray()) {
                if (c == '{') opens++;
                if (c == '}') closes++;
            }
            assertEquals(2, opens);
            assertEquals(2, closes);
        }
    }

    // ================================================================
    // stationTagToJson / stationTagsToJson
    // ================================================================

    @Nested
    class StationTagToJson {

        @Test
        void basicFieldsPresent() {
            StationTag t = StationTag.create("t1", "Terminal", "hub", 0xFF00FF,
                    List.of("Alpha", "Beta"));
            String json = TrainJsonUtil.stationTagToJson(t);
            assertTrue(json.contains("\"id\":\"t1\""));
            assertTrue(json.contains("\"name\":\"Terminal\""));
            assertTrue(json.contains("\"type\":\"hub\""));
            assertTrue(json.contains("\"color\":16711935"));
            assertTrue(json.contains("\"stationNames\":[\"Alpha\",\"Beta\"]")
                    || json.contains("\"stationNames\":[\"Alpha\",\"Beta\".")
                    || json.contains("\"Alpha\"") && json.contains("\"Beta\""));
        }

        @Test
        void emptyStationNamesProducesEmptyArray() {
            StationTag t = StationTag.create("t", "n", "", 0);
            String json = TrainJsonUtil.stationTagToJson(t);
            assertTrue(json.contains("\"stationNames\":[]"));
        }
    }

    @Nested
    class StationTagsToJson {

        @Test
        void emptyList() {
            assertEquals("[]", TrainJsonUtil.stationTagsToJson(List.of()));
        }

        @Test
        void multiItemWrapped() {
            List<StationTag> list = List.of(
                    StationTag.create("a", "A", "t", 1),
                    StationTag.create("b", "B", "t", 2));
            String json = TrainJsonUtil.stationTagsToJson(list);
            assertTrue(json.startsWith("["));
            assertTrue(json.endsWith("]"));
            int opens = 0;
            for (char c : json.toCharArray()) {
                if (c == '{') opens++;
            }
            assertEquals(2, opens);
        }
    }

    // ================================================================
    // metadataToJson / metadataListToJson
    // ================================================================

    @Nested
    class MetadataToJson {

        @Test
        void allFieldsPresent() {
            TrainMetadata m = new TrainMetadata("t1", "Express", "cat1", "line1",
                    0x123456, "fast", 1_000L);
            String json = TrainJsonUtil.metadataToJson(m);
            assertTrue(json.contains("\"trainId\":\"t1\""));
            assertTrue(json.contains("\"trainName\":\"Express\""));
            assertTrue(json.contains("\"categoryId\":\"cat1\""));
            assertTrue(json.contains("\"lineId\":\"line1\""));
            assertTrue(json.contains("\"color\":1193046"));
            assertTrue(json.contains("\"notes\":\"fast\""));
            assertTrue(json.contains("\"lastUpdatedMs\":1000"));
        }

        @Test
        void defaultMetadataColorAndNotes() {
            TrainMetadata m = TrainMetadata.create("t", "n");
            String json = TrainJsonUtil.metadataToJson(m);
            assertTrue(json.contains("\"color\":-1"));
            assertTrue(json.contains("\"notes\":\"\""));
        }
    }

    @Nested
    class MetadataListToJson {

        @Test
        void emptyList() {
            assertEquals("[]", TrainJsonUtil.metadataListToJson(List.of()));
        }

        @Test
        void multiItemWrapped() {
            List<TrainMetadata> list = List.of(
                    TrainMetadata.create("a", "A"),
                    TrainMetadata.create("b", "B"),
                    TrainMetadata.create("c", "C"));
            String json = TrainJsonUtil.metadataListToJson(list);
            assertTrue(json.startsWith("["));
            assertTrue(json.endsWith("]"));
            int opens = 0;
            for (char c : json.toCharArray()) {
                if (c == '{') opens++;
            }
            assertEquals(3, opens);
        }
    }

    // ================================================================
    // departureToJson / departuresToJson
    // ================================================================

    @Nested
    class DepartureToJson {

        @Test
        void arrivalRecordDirectionIsArrival() {
            DepartureRecord r = DepartureRecord.arrival(123456L, "t1", "Express",
                    "Central", "l1", "A");
            String json = TrainJsonUtil.departureToJson(r);
            assertTrue(json.contains("\"ts\":123456"));
            assertTrue(json.contains("\"trainId\":\"t1\""));
            assertTrue(json.contains("\"stationName\":\"Central\""));
            assertTrue(json.contains("\"direction\":\"arrival\""));
            assertTrue(json.contains("\"platform\":\"A\""));
        }

        @Test
        void departureRecordDirectionIsDeparture() {
            DepartureRecord r = DepartureRecord.departure(789L, "t2", "Local",
                    "North", "l2", "B2");
            String json = TrainJsonUtil.departureToJson(r);
            assertTrue(json.contains("\"ts\":789"));
            assertTrue(json.contains("\"direction\":\"departure\""));
            assertTrue(json.contains("\"platform\":\"B2\""));
        }

        @Test
        void longTimestampUnquoted() {
            DepartureRecord r = new DepartureRecord(Long.MAX_VALUE, "t", "n", "s",
                    "l", "arrival", "");
            String json = TrainJsonUtil.departureToJson(r);
            assertTrue(json.contains("\"ts\":" + Long.MAX_VALUE));
        }
    }

    @Nested
    class DeparturesToJson {

        @Test
        void emptyList() {
            assertEquals("[]", TrainJsonUtil.departuresToJson(List.of()));
        }

        @Test
        void singleItemWrapped() {
            DepartureRecord r = DepartureRecord.arrival(1L, "t", "n", "s", "l", "1");
            String json = TrainJsonUtil.departuresToJson(List.of(r));
            assertTrue(json.startsWith("["));
            assertTrue(json.endsWith("]"));
            assertTrue(json.contains("\"direction\":\"arrival\""));
        }

        @Test
        void multiItemNoTrailingComma() {
            List<DepartureRecord> list = List.of(
                    DepartureRecord.arrival(1L, "a", "A", "s", "l", "1"),
                    DepartureRecord.departure(2L, "b", "B", "s", "l", "2"));
            String json = TrainJsonUtil.departuresToJson(list);
            assertFalse(json.endsWith(",]"));
            int opens = 0;
            for (char c : json.toCharArray()) {
                if (c == '{') opens++;
            }
            assertEquals(2, opens);
        }
    }

    // ================================================================
    // routeOptionToJson / routeOptionsToJson
    // ================================================================

    @Nested
    class RouteOptionToJson {

        @Test
        void basicFieldsPresent() {
            RouteOption r = new RouteOption("Alpha", "Beta",
                    List.of("Alpha", "Mid", "Beta"), 42.5, 1500L);
            String json = TrainJsonUtil.routeOptionToJson(r);
            assertTrue(json.contains("\"fromStation\":\"Alpha\""));
            assertTrue(json.contains("\"toStation\":\"Beta\""));
            assertTrue(json.contains("\"totalDistance\":42.5"));
            assertTrue(json.contains("\"estimatedTimeMs\":1500"));
            assertTrue(json.contains("\"hopCount\":3"));
        }

        @Test
        void hopsArrayEmbedded() {
            RouteOption r = new RouteOption("A", "C", List.of("A", "B", "C"), 2.0, 0L);
            String json = TrainJsonUtil.routeOptionToJson(r);
            int start = json.indexOf("\"hops\":[");
            int end = json.indexOf("],\"totalDistance\"");
            String section = json.substring(start, end);
            assertTrue(section.contains("\"A\""));
            assertTrue(section.contains("\"B\""));
            assertTrue(section.contains("\"C\""));
            assertEquals(2, countChar(section, ','));
        }

        @Test
        void hopsEscapingDelegatedToQuote() {
            RouteOption r = new RouteOption("A", "C", List.of("X\"1", "Y\\2"), 0.0, 0L);
            String json = TrainJsonUtil.routeOptionToJson(r);
            assertTrue(json.contains("\"X\\\"1\""));
            assertTrue(json.contains("\"Y\\\\2\""));
        }

        @Test
        void emptyHopsArray() {
            RouteOption r = new RouteOption("A", "B", List.of(), 0.0, 0L);
            String json = TrainJsonUtil.routeOptionToJson(r);
            assertTrue(json.contains("\"hops\":[]"));
            assertTrue(json.contains("\"hopCount\":0"));
        }
    }

    @Nested
    class RouteOptionsToJson {

        @Test
        void emptyList() {
            assertEquals("[]", TrainJsonUtil.routeOptionsToJson(List.of()));
        }

        @Test
        void multiItemWrapped() {
            List<RouteOption> list = List.of(
                    new RouteOption("A", "B", List.of("A", "B"), 1.0, 100L),
                    new RouteOption("A", "B", List.of("A", "X", "B"), 2.0, 200L));
            String json = TrainJsonUtil.routeOptionsToJson(list);
            assertTrue(json.startsWith("["));
            assertTrue(json.endsWith("]"));
            assertFalse(json.endsWith(",]"));
            int opens = 0;
            for (char c : json.toCharArray()) {
                if (c == '{') opens++;
            }
            assertEquals(2, opens);
        }
    }

    // ================================================================
    // helpers
    // ================================================================

    private static int countChar(String s, char target) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == target) n++;
        }
        return n;
    }

    private static int countSubstring(String haystack, String needle) {
        int n = 0;
        int idx = 0;
        while ((idx = haystack.indexOf(needle, idx)) != -1) {
            n++;
            idx += needle.length();
        }
        return n;
    }
}

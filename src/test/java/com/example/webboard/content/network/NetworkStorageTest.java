package com.example.webboard.content.network;

import com.example.webboard.content.network.NetworkDefinition.NetworkMember;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkStorageTest {

    private NetworkStorage storage;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() throws Exception {
        System.setProperty("user.dir", tempDir.toAbsolutePath().toString());
        storage = NetworkStorage.get();
        resetSingletonState(storage);
        storage.init();
        assertTrue(storage.isInitialized());
        assertEquals(0, storage.size());
    }

    @SuppressWarnings("unchecked")
    private void resetSingletonState(Object target) throws Exception {
        for (Field f : target.getClass().getDeclaredFields()) {
            f.setAccessible(true);
            if (f.getType() == ConcurrentHashMap.class) {
                ((ConcurrentHashMap<?, ?>) f.get(target)).clear();
            } else if (f.getType() == AtomicInteger.class) {
                ((AtomicInteger) f.get(target)).set(0);
            } else if (f.getType() == boolean.class) {
                f.set(target, false);
            }
        }
    }

    @Nested
    class InitLifecycle {

        @Test
        void firstInit_withoutFile_createsEmptyStorage() {
            assertFalse(Files.exists(tempDir.resolve("config/webboard-networks.json")));
            assertEquals(0, storage.size());
            assertEquals(List.of(), storage.all());
        }

        @Test
        void doubleInit_isIdempotent() {
            storage.init();
            storage.init();
            assertTrue(storage.isInitialized());
            assertEquals(0, storage.size());
        }

        @Test
        void closeThenInit_resetsInitializedFlag() {
            storage.close();
            assertFalse(storage.isInitialized());
            storage.init();
            assertTrue(storage.isInitialized());
        }

        @Test
        void crudBeforeInit_returnsNull() throws Exception {
            storage.close();
            NetworkMember member = new NetworkMember("board1", "producer", null, 0);
            assertNull(storage.create("n1", List.of(member)));
            assertNull(storage.update("nonexistent", "new", List.of()));
            assertFalse(storage.delete("anything"));
        }
    }

    @Nested
    class CreateAndIds {

        @Test
        void createAssignsIncrementingNetIds() {
            NetworkMember m = new NetworkMember("b1", "producer", null, 0);
            NetworkDefinition n1 = storage.create("Net A", List.of(m));
            NetworkDefinition n2 = storage.create("Net B", List.of(m));
            assertEquals("net-1", n1.id());
            assertEquals("net-2", n2.id());
        }

        @Test
        void createCopiesMembersList() {
            List<NetworkMember> members = new ArrayList<>();
            members.add(new NetworkMember("b1", "producer", null, 0));
            NetworkDefinition n = storage.create("Net", members);
            members.add(new NetworkMember("b2", "consumer", null, 0));
            assertEquals(1, storage.get(n.id()).members().size());
        }

        @Test
        void createPersistsToDisk() throws Exception {
            NetworkMember m = new NetworkMember("b1", "producer", null, 0);
            storage.create("Net", List.of(m));
            Path dbFile = tempDir.resolve("config/webboard-networks.json");
            assertTrue(Files.exists(dbFile));
            String content = Files.readString(dbFile);
            assertTrue(content.contains("net-1"));
            assertTrue(content.contains("Net"));
            assertTrue(content.contains("b1"));
        }
    }

    @Nested
    class UpdateDeleteGet {

        @Test
        void updateExisting_returnsUpdatedDef() {
            NetworkMember m1 = new NetworkMember("b1", "producer", null, 0);
            NetworkDefinition created = storage.create("Original", List.of(m1));
            NetworkMember m2 = new NetworkMember("b2", "consumer", null, 1);
            NetworkDefinition updated = storage.update(created.id(), "Renamed", List.of(m2));
            assertNotNull(updated);
            assertEquals("Renamed", updated.name());
            assertEquals(1, updated.members().size());
            assertEquals("consumer", updated.members().get(0).role());
        }

        @Test
        void updateNonexistent_returnsNull() {
            assertNull(storage.update("net-999", "nope", List.of()));
        }

        @Test
        void deleteExisting_returnsTrue() {
            NetworkMember m = new NetworkMember("b1", "producer", null, 0);
            NetworkDefinition created = storage.create("Net", List.of(m));
            assertTrue(storage.delete(created.id()));
            assertNull(storage.get(created.id()));
            assertEquals(0, storage.size());
        }

        @Test
        void deleteNonexistent_returnsFalse() {
            assertFalse(storage.delete("net-999"));
        }

        @Test
        void all_returnsSnapshot() {
            NetworkMember m = new NetworkMember("b1", "producer", null, 0);
            storage.create("N1", List.of(m));
            storage.create("N2", List.of(m));
            List<NetworkDefinition> snapshot = storage.all();
            assertEquals(2, snapshot.size());
            snapshot.clear();
            assertEquals(2, storage.size());
        }

        @Test
        void sizeReflectsCurrentCount() {
            NetworkMember m = new NetworkMember("b1", "producer", null, 0);
            storage.create("N1", List.of(m));
            assertEquals(1, storage.size());
            storage.create("N2", List.of(m));
            assertEquals(2, storage.size());
        }
    }

    @Nested
    class PersistenceRoundTrip {

        @Test
        void loadExistingFile_roundTripsNetworks() throws Exception {
            String json = "{\"networks\":[" +
                    "{\"id\":\"net-5\",\"name\":\"Stress Factory\",\"members\":[" +
                    "{\"boardName\":\"engine_1\",\"role\":\"producer\",\"label\":\"Engine\",\"lineIndex\":0}," +
                    "{\"boardName\":\"crusher_1\",\"role\":\"consumer\",\"label\":\"C\",\"lineIndex\":1}" +
                    "]}," +
                    "{\"id\":\"net-10\",\"name\":\"Flywheel Bank\",\"members\":[]}" +
                    "]}";
            Files.createDirectories(tempDir.resolve("config"));
            Files.writeString(tempDir.resolve("config/webboard-networks.json"), json);

            resetSingletonState(storage);
            storage.init();

            assertEquals(2, storage.size());
            NetworkDefinition factory = storage.get("net-5");
            assertNotNull(factory);
            assertEquals("Stress Factory", factory.name());
            assertEquals(2, factory.members().size());
            assertEquals("producer", factory.members().get(0).role());
            assertEquals("Engine", factory.members().get(0).label());
            assertEquals(1, factory.members().get(1).lineIndex());

            NetworkMember m = new NetworkMember("x", "producer", null, 0);
            NetworkDefinition next = storage.create("New", List.of(m));
            assertEquals("net-11", next.id());
        }

        @Test
        void corruptFile_startsFresh() throws Exception {
            Files.createDirectories(tempDir.resolve("config"));
            Files.writeString(tempDir.resolve("config/webboard-networks.json"), "this is not json {{{");
            resetSingletonState(storage);
            storage.init();
            assertTrue(storage.isInitialized());
            assertEquals(0, storage.size());
        }

        @Test
        void emptyJsonObject_startsFresh() throws Exception {
            Files.createDirectories(tempDir.resolve("config"));
            Files.writeString(tempDir.resolve("config/webboard-networks.json"), "{}");
            resetSingletonState(storage);
            storage.init();
            assertEquals(0, storage.size());
        }

        @Test
        void emptyNetworksArray_returnsZero() throws Exception {
            Files.createDirectories(tempDir.resolve("config"));
            Files.writeString(tempDir.resolve("config/webboard-networks.json"), "{\"networks\":[]}");
            resetSingletonState(storage);
            storage.init();
            assertEquals(0, storage.size());
        }
    }

    @Nested
    class ParserEdgeCases {

        @Test
        void extraWhitespace_handled() throws Exception {
            String json = "{ \"networks\" : [\n  { \"id\" : \"net-1\" , \"name\" : \"Test\" , \"members\" : [\n    { \"boardName\" : \"b1\" , \"role\" : \"producer\" }\n  ] }\n] }";
            Files.createDirectories(tempDir.resolve("config"));
            Files.writeString(tempDir.resolve("config/webboard-networks.json"), json);
            resetSingletonState(storage);
            storage.init();
            assertEquals(1, storage.size());
        }

        @Test
        void unknownTopLevelField_skipped() throws Exception {
            String json = "{\"version\":2,\"networks\":[{\"id\":\"net-1\",\"name\":\"T\",\"members\":[{\"boardName\":\"b1\",\"role\":\"producer\"}]}]}";
            Files.createDirectories(tempDir.resolve("config"));
            Files.writeString(tempDir.resolve("config/webboard-networks.json"), json);
            resetSingletonState(storage);
            storage.init();
            assertEquals(1, storage.size());
        }

        @Test
        void unknownMemberField_skipped() throws Exception {
            String json = "{\"networks\":[{\"id\":\"net-1\",\"name\":\"T\",\"members\":[{\"boardName\":\"b1\",\"role\":\"producer\",\"extraField\":\"ignored\",\"lineIndex\":5}]}]}";
            Files.createDirectories(tempDir.resolve("config"));
            Files.writeString(tempDir.resolve("config/webboard-networks.json"), json);
            resetSingletonState(storage);
            storage.init();
            assertEquals(5, storage.get("net-1").members().get(0).lineIndex());
        }

        @Test
        void missingMemberDefaults_producerRole() throws Exception {
            String json = "{\"networks\":[{\"id\":\"net-1\",\"name\":\"T\",\"members\":[{\"boardName\":\"b1\"}]}]}";
            Files.createDirectories(tempDir.resolve("config"));
            Files.writeString(tempDir.resolve("config/webboard-networks.json"), json);
            resetSingletonState(storage);
            storage.init();
            assertEquals("producer", storage.get("net-1").members().get(0).role());
        }

        @Test
        void missingNetworkId_skipped() throws Exception {
            String json = "{\"networks\":[{\"id\":\"net-1\",\"name\":\"Good\",\"members\":[{\"boardName\":\"a\",\"role\":\"producer\"}]},{\"name\":\"Bad\",\"members\":[{\"boardName\":\"b\",\"role\":\"consumer\"}]}]}";
            Files.createDirectories(tempDir.resolve("config"));
            Files.writeString(tempDir.resolve("config/webboard-networks.json"), json);
            resetSingletonState(storage);
            storage.init();
            assertEquals(1, storage.size());
            assertNotNull(storage.get("net-1"));
        }

        @Test
        void missingMemberBoardName_skipped() throws Exception {
            String json = "{\"networks\":[{\"id\":\"net-1\",\"name\":\"T\",\"members\":[{\"boardName\":\"good\",\"role\":\"producer\",\"lineIndex\":0},{\"role\":\"consumer\",\"lineIndex\":1}]}]}";
            Files.createDirectories(tempDir.resolve("config"));
            Files.writeString(tempDir.resolve("config/webboard-networks.json"), json);
            resetSingletonState(storage);
            storage.init();
            assertEquals(1, storage.get("net-1").members().size());
            assertEquals("good", storage.get("net-1").members().get(0).boardName());
        }

        @Test
        void escapedStrings_roundTrip() throws Exception {
            String json = "{\"networks\":[{\"id\":\"net-1\",\"name\":\"Line\\nBreak\",\"members\":[{\"boardName\":\"Engine \\\"Alpha\\\"\",\"role\":\"producer\",\"label\":\"C:\\\\path\"}]}]}";
            Files.createDirectories(tempDir.resolve("config"));
            Files.writeString(tempDir.resolve("config/webboard-networks.json"), json);
            resetSingletonState(storage);
            storage.init();
            NetworkDefinition n = storage.get("net-1");
            assertEquals("Line\nBreak", n.name());
            assertEquals("Engine \"Alpha\"", n.members().get(0).boardName());
            assertEquals("C:\\path", n.members().get(0).label());
        }

        @Test
        void unicodeEscape_roundTrip() throws Exception {
            String json = "{\"networks\":[{\"id\":\"net-1\",\"name\":\"\\u4e2d\\u6587\",\"members\":[{\"boardName\":\"b1\",\"role\":\"producer\"}]}]}";
            Files.createDirectories(tempDir.resolve("config"));
            Files.writeString(tempDir.resolve("config/webboard-networks.json"), json);
            resetSingletonState(storage);
            storage.init();
            assertEquals("中文", storage.get("net-1").name());
        }
    }

    @Nested
    class SaveAtomicity {

        @Test
        void saveCreatesTmpFileThenMoves() throws Exception {
            NetworkMember m = new NetworkMember("b1", "producer", null, 0);
            storage.create("Net", List.of(m));
            Path dbFile = tempDir.resolve("config/webboard-networks.json");
            Path tmpFile = tempDir.resolve("config/webboard-networks.json.tmp");
            assertTrue(Files.exists(dbFile));
            assertFalse(Files.exists(tmpFile), "tmp file should be gone after atomic move");
        }
    }
}

package dev.zeffut.chunkbasemod.seed;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.zeffut.chunkbasemod.crack.PillarObservation;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.world.VanillaDimensions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeedProfilesTest {

    private static final PlayedWorld SERVER = PlayedWorld.server("Play.Example.net:25565");
    private static final SeedProfiles.StoredSeed STORED =
        new SeedProfiles.StoredSeed(-4172144997902289642L, SeedSource.THIRD_PARTY, SeedState.CANDIDATE);

    @TempDir
    Path dir;

    @Test
    void aSavedSeedIsReadBackExactlyByAnotherInstance() {
        new SeedProfiles(dir).saveSeed(SERVER, STORED);

        assertEquals(Optional.of(STORED), new SeedProfiles(dir).seed(SERVER));
        assertEquals(Optional.of(STORED), new SeedProfiles(dir).seed(PlayedWorld.server("play.example.net:25565")));
        assertEquals(Optional.empty(), new SeedProfiles(dir).seed(PlayedWorld.singleplayer("play.example.net:25565")));
    }

    @Test
    void theFileIsVersionedJsonWithTheWorldSeedAsAString() throws IOException {
        new SeedProfiles(dir).saveSeed(SERVER, STORED);

        JsonObject json = JsonParser.parseString(Files.readString(onlyFile())).getAsJsonObject();
        assertEquals(SeedProfiles.FORMAT, json.get("format").getAsInt());
        assertEquals("server", json.getAsJsonObject("world").get("kind").getAsString());
        assertEquals("play.example.net:25565", json.getAsJsonObject("world").get("id").getAsString());
        assertEquals("-4172144997902289642", json.getAsJsonObject("seed").get("worldSeed").getAsString());
        assertEquals("third_party", json.getAsJsonObject("seed").get("source").getAsString());
        assertEquals("candidate", json.getAsJsonObject("seed").get("state").getAsString());
    }

    @Test
    void fieldsFromANewerVersionSurviveARewrite() throws IOException {
        SeedProfiles profiles = new SeedProfiles(dir);
        profiles.saveSeed(SERVER, STORED);
        Path file = onlyFile();
        JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        json.addProperty("format", 99);
        json.add("completed", JsonParser.parseString("[{\"kind\":\"village\",\"x\":10,\"z\":-20}]"));
        Files.writeString(file, json.toString());

        profiles.saveSeed(SERVER, new SeedProfiles.StoredSeed(42, SeedSource.MANUAL, SeedState.CONFIRMED));
        profiles.forgetSeed(SERVER);

        JsonObject rewritten = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assertEquals(99, rewritten.get("format").getAsInt());
        assertEquals("village", rewritten.getAsJsonArray("completed").get(0).getAsJsonObject().get("kind").getAsString());
        assertEquals(Optional.empty(), profiles.seed(SERVER));
    }

    @Test
    void writesLeaveNoTemporaryFileBehind() throws IOException {
        SeedProfiles profiles = new SeedProfiles(dir);
        for (int i = 0; i < 5; i++) {
            profiles.saveSeed(SERVER, new SeedProfiles.StoredSeed(i, SeedSource.MANUAL, SeedState.CANDIDATE));
        }

        assertEquals(1, files().size());
        assertEquals(4L, profiles.seed(SERVER).orElseThrow().worldSeed());
    }

    @Test
    void anUnreadableProfileCountsAsNoSeed() throws IOException {
        Files.createDirectories(dir);
        new SeedProfiles(dir).saveSeed(SERVER, STORED);
        Files.writeString(onlyFile(), "{ not json");

        assertEquals(Optional.empty(), new SeedProfiles(dir).seed(SERVER));
    }

    @Test
    void worldsWhoseNamesSanitiseAlikeGetTheirOwnProfile() {
        SeedProfiles profiles = new SeedProfiles(dir);
        PlayedWorld a = PlayedWorld.singleplayer("My World!"), b = PlayedWorld.singleplayer("My World?");
        profiles.saveSeed(a, new SeedProfiles.StoredSeed(1, SeedSource.SINGLEPLAYER, SeedState.CONFIRMED));
        profiles.saveSeed(b, new SeedProfiles.StoredSeed(2, SeedSource.SINGLEPLAYER, SeedState.CONFIRMED));

        assertEquals(1L, profiles.seed(a).orElseThrow().worldSeed());
        assertEquals(2L, profiles.seed(b).orElseThrow().worldSeed());
    }

    private static final SeedProfiles.StoredCrack CRACK = new SeedProfiles.StoredCrack(List.of(
        new StructureObservation(StructureObservation.Kind.DESERT_PYRAMID, 12, -40),
        new StructureObservation(StructureObservation.Kind.SHIPWRECK, -103, 7)), true);

    @Test
    void theCrackObservationsAndWhetherItCollectsAreReadBackByAnotherInstanceAlongTheSeed() {
        SeedProfiles profiles = new SeedProfiles(dir);
        profiles.saveSeed(SERVER, STORED);
        profiles.saveCrack(SERVER, CRACK);

        assertEquals(CRACK, new SeedProfiles(dir).crack(SERVER));
        assertEquals(Optional.of(STORED), new SeedProfiles(dir).seed(SERVER));
        assertEquals(SeedProfiles.StoredCrack.NONE, new SeedProfiles(dir).crack(PlayedWorld.server("other.example.net")));
    }

    @Test
    void theCrackIsStoredAsReadableKindsAndChunks() throws IOException {
        new SeedProfiles(dir).saveCrack(SERVER, CRACK);

        JsonObject json = JsonParser.parseString(Files.readString(onlyFile())).getAsJsonObject();
        assertEquals(SeedProfiles.FORMAT, json.get("format").getAsInt());
        JsonObject crack = json.getAsJsonObject("crack");
        assertTrue(crack.get("collecting").getAsBoolean());
        JsonObject first = crack.getAsJsonArray("observations").get(0).getAsJsonObject();
        assertEquals("desert_pyramid", first.get("kind").getAsString());
        assertEquals(12, first.get("chunkX").getAsInt());
        assertEquals(-40, first.get("chunkZ").getAsInt());
    }

    @Test
    void aCrackSavedBeforeTicket25DoesNotCollectAndItsPauseIsDropped() throws IOException {
        // Before ticket 25 a Crack collected unless "paused": an unpaused one says nothing of the player's wish to
        // collect on that server, and the Crack is off by default now.
        new SeedProfiles(dir).saveSeed(SERVER, STORED);
        Path file = onlyFile();
        JsonObject old = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        old.add("crack", JsonParser.parseString("{\"paused\": false, \"observations\": [{\"kind\": \"igloo\", \"chunkX\": 3, \"chunkZ\": 4}]}"));
        Files.writeString(file, old.toString());
        SeedProfiles profiles = new SeedProfiles(dir);

        SeedProfiles.StoredCrack read = profiles.crack(SERVER);
        assertFalse(read.collecting());
        assertEquals(List.of(new StructureObservation(StructureObservation.Kind.IGLOO, 3, 4)), read.observations());

        profiles.saveCrack(SERVER, read);
        JsonObject crack = JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("crack");
        assertFalse(crack.has("paused"), crack.toString());
        assertFalse(crack.get("collecting").getAsBoolean());
    }

    @Test
    void filterObservationsAreStoredUnderTheirOwnKindsAndReadBack() throws IOException {
        SeedProfiles.StoredCrack filters = new SeedProfiles.StoredCrack(List.of(
            new StructureObservation(StructureObservation.Kind.BURIED_TREASURE, 5, -6),
            new StructureObservation(StructureObservation.Kind.OCEAN_MONUMENT, 30, 2),
            new StructureObservation(StructureObservation.Kind.TRIAL_CHAMBERS, -70, 41),
            new StructureObservation(StructureObservation.Kind.END_CITY, 100, -200)), false);
        new SeedProfiles(dir).saveCrack(SERVER, filters);

        JsonObject json = JsonParser.parseString(Files.readString(onlyFile())).getAsJsonObject();
        List<String> kinds = new java.util.ArrayList<>();
        json.getAsJsonObject("crack").getAsJsonArray("observations").forEach(o -> kinds.add(o.getAsJsonObject().get("kind").getAsString()));
        assertEquals(List.of("buried_treasure", "ocean_monument", "trial_chambers", "end_city"), kinds);
        assertEquals(filters, new SeedProfiles(dir).crack(SERVER));
    }

    @Test
    void aFormat1ProfileHasNoCrackAndObservationsOfUnknownKindsAreSkipped() throws IOException {
        Files.createDirectories(dir);
        SeedProfiles profiles = new SeedProfiles(dir);
        profiles.saveSeed(SERVER, STORED);
        Path file = onlyFile();
        JsonObject v1 = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        v1.addProperty("format", 1);
        Files.writeString(file, v1.toString());
        assertEquals(SeedProfiles.StoredCrack.NONE, profiles.crack(SERVER));

        v1.add("crack", JsonParser.parseString("{\"observations\": [{\"kind\": \"woodland_mansion\", \"chunkX\": 1, \"chunkZ\": 2},"
            + "{\"kind\": \"igloo\", \"chunkX\": 3, \"chunkZ\": 4}], \"future\": 1}"));
        Files.writeString(file, v1.toString());
        assertEquals(new SeedProfiles.StoredCrack(List.of(new StructureObservation(StructureObservation.Kind.IGLOO, 3, 4)), false),
            profiles.crack(SERVER));
    }

    @Test
    void theEndPillarsAreStoredAsTheirHeightsAndReadBack() throws IOException {
        PillarObservation pillars = new PillarObservation(List.of(85, 76, 103, 97, 79, 88, 100, 82, 91, 94));
        SeedProfiles.StoredCrack withPillars = new SeedProfiles.StoredCrack(CRACK.observations(), false, Optional.of(pillars));
        new SeedProfiles(dir).saveCrack(SERVER, withPillars);

        JsonObject crack = JsonParser.parseString(Files.readString(onlyFile())).getAsJsonObject().getAsJsonObject("crack");
        assertEquals(JsonParser.parseString("[85, 76, 103, 97, 79, 88, 100, 82, 91, 94]"), crack.get("pillars"));
        assertEquals(withPillars, new SeedProfiles(dir).crack(SERVER));
        assertEquals(Optional.empty(), CRACK.pillars());

        // A reset forgets them.
        new SeedProfiles(dir).saveCrack(SERVER, CRACK);
        assertEquals(CRACK, new SeedProfiles(dir).crack(SERVER));
    }

    @Test
    void pillarsThisVersionCannotReadAreSkippedAndTheRestOfTheCrackKept() throws IOException {
        new SeedProfiles(dir).saveCrack(SERVER, CRACK);
        Path file = onlyFile();
        for (String unreadable : List.of("[76, 79]", "\"high\"", "{\"heights\": [1]}", "[76, 76, 79, 82, 85, 88, 91, 94, 97, 100]")) {
            JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            json.getAsJsonObject("crack").add("pillars", JsonParser.parseString(unreadable));
            Files.writeString(file, json.toString());

            assertEquals(CRACK, new SeedProfiles(dir).crack(SERVER), unreadable);
            // Written back without pillars, a form of a later version is kept.
            new SeedProfiles(dir).saveCrack(SERVER, CRACK);
            assertEquals(JsonParser.parseString(unreadable),
                JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("crack").get("pillars"));
        }
    }

    @Test
    void forgettingTheSeedKeepsTheCrack() {
        SeedProfiles profiles = new SeedProfiles(dir);
        profiles.saveSeed(SERVER, STORED);
        profiles.saveCrack(SERVER, CRACK);
        profiles.forgetSeed(SERVER);

        assertEquals(CRACK, profiles.crack(SERVER));
    }

    private static final Pin PIN = new Pin("3f2a", "Village", 0x40A0F0, VanillaDimensions.NETHER, -268, 64, 349,
        Optional.of(new Pin.FeatureRef("fortress", -268, 349)));

    @Test
    void pinsAreStoredAsReadableJsonWithTheirWaypointsAndReadBack() throws IOException {
        SeedProfiles.StoredPin stored = new SeedProfiles.StoredPin(PIN, Map.of("journeymap", "chunkbasemod_3f2a"));
        new SeedProfiles(dir).saveSeed(SERVER, STORED);
        new SeedProfiles(dir).savePins(SERVER, List.of(stored));

        JsonObject json = JsonParser.parseString(Files.readString(onlyFile())).getAsJsonObject();
        assertEquals(SeedProfiles.FORMAT, json.get("format").getAsInt());
        assertEquals(JsonParser.parseString("""
            {"id": "3f2a", "name": "Village", "colour": "#40a0f0", "dimension": "minecraft:the_nether", "x": -268, "y": 64, "z": 349,
             "feature": {"kind": "fortress", "x": -268, "z": 349}, "waypoints": {"journeymap": "chunkbasemod_3f2a"}}"""),
            json.getAsJsonArray("pins").get(0));
        assertEquals(List.of(stored), new SeedProfiles(dir).pins(SERVER));
        assertEquals(Optional.of(STORED), new SeedProfiles(dir).seed(SERVER));
        assertEquals(List.of(), new SeedProfiles(dir).pins(PlayedWorld.server("other.example.net")));
    }

    @Test
    void pinFieldsAndPinEntriesOfALaterVersionSurviveARewrite() throws IOException {
        SeedProfiles profiles = new SeedProfiles(dir);
        profiles.savePins(SERVER, List.of(new SeedProfiles.StoredPin(PIN, Map.of())));
        Path file = onlyFile();
        JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        json.getAsJsonArray("pins").get(0).getAsJsonObject().addProperty("icon", "star");
        json.getAsJsonArray("pins").add(JsonParser.parseString("{\"id\": \"later\", \"shape\": \"area\"}"));
        Files.writeString(file, json.toString());

        assertEquals(List.of(new SeedProfiles.StoredPin(PIN, Map.of())), profiles.pins(SERVER));
        profiles.savePins(SERVER, List.of(new SeedProfiles.StoredPin(PIN.withName("Home"), Map.of())));

        JsonObject rewritten = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        JsonObject first = rewritten.getAsJsonArray("pins").get(0).getAsJsonObject();
        assertEquals("Home", first.get("name").getAsString());
        assertEquals("star", first.get("icon").getAsString());
        assertEquals(JsonParser.parseString("{\"id\": \"later\", \"shape\": \"area\"}"), rewritten.getAsJsonArray("pins").get(1));
    }

    @Test
    void aFormat2ProfileHasNoPins() throws IOException {
        new SeedProfiles(dir).saveCrack(SERVER, CRACK);
        Path file = onlyFile();
        JsonObject v2 = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        v2.addProperty("format", 2);
        Files.writeString(file, v2.toString());

        assertEquals(List.of(), new SeedProfiles(dir).pins(SERVER));
        assertEquals(CRACK, new SeedProfiles(dir).crack(SERVER));
    }

    private static final SeedProfiles.FeatureMark VILLAGE_DONE = new SeedProfiles.FeatureMark(VanillaDimensions.OVERWORLD, "village", -17, 21);
    private static final SeedProfiles.FeatureMark FORTRESS_DONE = new SeedProfiles.FeatureMark(VanillaDimensions.NETHER, "fortress", 3, -8);

    @Test
    void completedFeaturesAreStoredInFormat4AsReadableJsonAndReadBackAlongTheRest() throws IOException {
        SeedProfiles.StoredPin pin = new SeedProfiles.StoredPin(PIN, Map.of());
        new SeedProfiles(dir).saveSeed(SERVER, STORED);
        new SeedProfiles(dir).savePins(SERVER, List.of(pin));
        new SeedProfiles(dir).saveCompleted(SERVER, List.of(VILLAGE_DONE, FORTRESS_DONE));

        JsonObject json = JsonParser.parseString(Files.readString(onlyFile())).getAsJsonObject();
        assertEquals(SeedProfiles.FORMAT, json.get("format").getAsInt());
        assertEquals(JsonParser.parseString("""
            [{"dimension": "minecraft:overworld", "kind": "village", "chunkX": -17, "chunkZ": 21},
             {"dimension": "minecraft:the_nether", "kind": "fortress", "chunkX": 3, "chunkZ": -8}]"""),
            json.getAsJsonArray("completed"));
        assertEquals(List.of(VILLAGE_DONE, FORTRESS_DONE), new SeedProfiles(dir).completed(SERVER));
        assertEquals(List.of(pin), new SeedProfiles(dir).pins(SERVER));
        assertEquals(Optional.of(STORED), new SeedProfiles(dir).seed(SERVER));
        assertEquals(List.of(), new SeedProfiles(dir).completed(PlayedWorld.server("other.example.net")));
    }

    @Test
    void completedFieldsAndEntriesOfALaterVersionSurviveARewrite() throws IOException {
        SeedProfiles profiles = new SeedProfiles(dir);
        profiles.saveCompleted(SERVER, List.of(VILLAGE_DONE));
        Path file = onlyFile();
        JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        json.addProperty("format", 7);
        json.getAsJsonArray("completed").get(0).getAsJsonObject().addProperty("date", "2026-12-02");
        json.getAsJsonArray("completed").add(JsonParser.parseString("{\"area\": [0, 0, 64, 64]}"));
        Files.writeString(file, json.toString());

        assertEquals(List.of(VILLAGE_DONE), profiles.completed(SERVER));
        profiles.saveCompleted(SERVER, List.of(VILLAGE_DONE, FORTRESS_DONE));

        JsonObject rewritten = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assertEquals(7, rewritten.get("format").getAsInt(), "a later format number is kept");
        JsonArray completed = rewritten.getAsJsonArray("completed");
        assertEquals("2026-12-02", completed.get(0).getAsJsonObject().get("date").getAsString(), "an unknown field stays on its entry");
        assertEquals("fortress", completed.get(1).getAsJsonObject().get("kind").getAsString());
        assertEquals(JsonParser.parseString("{\"area\": [0, 0, 64, 64]}"), completed.get(2), "an unreadable entry is kept");
        assertEquals(List.of(VILLAGE_DONE, FORTRESS_DONE), profiles.completed(SERVER));
    }

    @Test
    void aFormat3ProfileHasNoCompletedFeatures() throws IOException {
        new SeedProfiles(dir).savePins(SERVER, List.of(new SeedProfiles.StoredPin(PIN, Map.of())));
        Path file = onlyFile();
        JsonObject v3 = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        v3.addProperty("format", 3);
        Files.writeString(file, v3.toString());

        assertEquals(List.of(), new SeedProfiles(dir).completed(SERVER));
        new SeedProfiles(dir).saveCompleted(SERVER, List.of(VILLAGE_DONE));
        assertEquals(1, new SeedProfiles(dir).pins(SERVER).size(), "the Pins are kept");
        assertEquals(SeedProfiles.FORMAT, JsonParser.parseString(Files.readString(file)).getAsJsonObject().get("format").getAsInt(),
            "now the current format");
    }

    private static final SeedProfiles.FeatureMark PYRAMID_SEEN = new SeedProfiles.FeatureMark(VanillaDimensions.OVERWORLD, "desert_pyramid", 12, -40);
    private static final SeedProfiles.FeatureMark END_CITY_SEEN = new SeedProfiles.FeatureMark(VanillaDimensions.END, "end_city", 70, 3);

    @Test
    void observedFeaturesAreStoredInFormat5NextToTheCompletedOnes() throws IOException {
        new SeedProfiles(dir).saveSeed(SERVER, STORED);
        new SeedProfiles(dir).saveCompleted(SERVER, List.of(VILLAGE_DONE));
        new SeedProfiles(dir).saveObserved(SERVER, List.of(PYRAMID_SEEN, END_CITY_SEEN));

        JsonObject json = JsonParser.parseString(Files.readString(onlyFile())).getAsJsonObject();
        assertEquals(SeedProfiles.FORMAT, json.get("format").getAsInt());
        assertEquals(JsonParser.parseString("""
            [{"dimension": "minecraft:overworld", "kind": "desert_pyramid", "chunkX": 12, "chunkZ": -40},
             {"dimension": "minecraft:the_end", "kind": "end_city", "chunkX": 70, "chunkZ": 3}]"""),
            json.getAsJsonArray("observed"));
        assertEquals(List.of(PYRAMID_SEEN, END_CITY_SEEN), new SeedProfiles(dir).observed(SERVER));
        assertEquals(List.of(VILLAGE_DONE), new SeedProfiles(dir).completed(SERVER), "Completed and Observed are apart");
        assertEquals(Optional.of(STORED), new SeedProfiles(dir).seed(SERVER));
        assertEquals(List.of(), new SeedProfiles(dir).observed(PlayedWorld.server("other.example.net")));
    }

    @Test
    void observedFieldsAndEntriesOfALaterVersionSurviveARewrite() throws IOException {
        SeedProfiles profiles = new SeedProfiles(dir);
        profiles.saveObserved(SERVER, List.of(PYRAMID_SEEN));
        Path file = onlyFile();
        JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        json.addProperty("format", 9);
        json.getAsJsonArray("observed").get(0).getAsJsonObject().addProperty("seenAt", "2026-12-02");
        json.getAsJsonArray("observed").add(JsonParser.parseString("{\"biome\": \"minecraft:desert\"}"));
        Files.writeString(file, json.toString());

        assertEquals(List.of(PYRAMID_SEEN), profiles.observed(SERVER));
        profiles.saveObserved(SERVER, List.of(PYRAMID_SEEN, END_CITY_SEEN));

        JsonObject rewritten = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assertEquals(9, rewritten.get("format").getAsInt(), "a later format number is kept");
        JsonArray observed = rewritten.getAsJsonArray("observed");
        assertEquals("2026-12-02", observed.get(0).getAsJsonObject().get("seenAt").getAsString(), "an unknown field stays on its entry");
        assertEquals("end_city", observed.get(1).getAsJsonObject().get("kind").getAsString());
        assertEquals(JsonParser.parseString("{\"biome\": \"minecraft:desert\"}"), observed.get(2), "an unreadable entry is kept");
        assertEquals(List.of(PYRAMID_SEEN, END_CITY_SEEN), profiles.observed(SERVER));
    }

    @Test
    void aFormat4ProfileHasNoObservedFeaturesAndKeepsItsCompletedOnes() throws IOException {
        new SeedProfiles(dir).saveCompleted(SERVER, List.of(VILLAGE_DONE));
        Path file = onlyFile();
        JsonObject v4 = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        v4.addProperty("format", 4);
        Files.writeString(file, v4.toString());

        assertEquals(List.of(), new SeedProfiles(dir).observed(SERVER));
        new SeedProfiles(dir).saveObserved(SERVER, List.of(PYRAMID_SEEN));
        assertEquals(List.of(VILLAGE_DONE), new SeedProfiles(dir).completed(SERVER), "the Completed Features are kept");
        assertEquals(SeedProfiles.FORMAT, JsonParser.parseString(Files.readString(file)).getAsJsonObject().get("format").getAsInt(), "now the current format");
    }

    private static final StructureObservation PYRAMID = new StructureObservation(StructureObservation.Kind.DESERT_PYRAMID, 12, -40);
    private static final StructureObservation WRECK = new StructureObservation(StructureObservation.Kind.SHIPWRECK, -103, 7);
    private static final PillarObservation PILLARS = new PillarObservation(List.of(85, 76, 103, 97, 79, 88, 100, 82, 91, 94));

    @Test
    void worldFingerprintsAreStoredInFormat6OnObservationsPillarsAndObservedFeatures() throws IOException {
        SeedProfiles.StoredCrack crack = new SeedProfiles.StoredCrack(List.of(PYRAMID, WRECK), true, Optional.of(PILLARS),
            Map.of(PYRAMID, -42L), java.util.OptionalLong.of(-42L));
        new SeedProfiles(dir).saveCrack(SERVER, crack);
        new SeedProfiles(dir).saveObserved(SERVER, List.of(PYRAMID_SEEN, END_CITY_SEEN), Map.of(END_CITY_SEEN, 7L));

        JsonObject json = JsonParser.parseString(Files.readString(onlyFile())).getAsJsonObject();
        assertEquals(6, json.get("format").getAsInt());
        JsonArray observations = json.getAsJsonObject("crack").getAsJsonArray("observations");
        assertEquals("-42", observations.get(0).getAsJsonObject().get("fingerprint").getAsString(), "a string, like the World Seed");
        assertFalse(observations.get(1).getAsJsonObject().has("fingerprint"), "an unknown world");
        assertEquals("-42", json.getAsJsonObject("crack").get("pillarsFingerprint").getAsString());
        assertEquals("7", json.getAsJsonArray("observed").get(1).getAsJsonObject().get("fingerprint").getAsString());
        assertEquals(crack, new SeedProfiles(dir).crack(SERVER));
        assertEquals(Map.of(END_CITY_SEEN, 7L), new SeedProfiles(dir).observedFingerprints(SERVER));
        assertEquals(List.of(PYRAMID_SEEN, END_CITY_SEEN), new SeedProfiles(dir).observed(SERVER));

        new SeedProfiles(dir).saveObserved(SERVER, List.of(PYRAMID_SEEN, END_CITY_SEEN));
        assertEquals(Map.of(END_CITY_SEEN, 7L), new SeedProfiles(dir).observedFingerprints(SERVER), "a fingerprint stays on its entry");
    }

    @Test
    void aFormat5ProfileHasObservationsOfAnUnknownWorldNoFingerprintAndNothingSetAside() throws IOException {
        new SeedProfiles(dir).saveCrack(SERVER, CRACK);
        new SeedProfiles(dir).saveObserved(SERVER, List.of(PYRAMID_SEEN));
        Path file = onlyFile();
        JsonObject v5 = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        v5.addProperty("format", 5);
        Files.writeString(file, v5.toString());

        SeedProfiles profiles = new SeedProfiles(dir);
        assertEquals(CRACK.observations(), profiles.crack(SERVER).observations());
        assertEquals(Map.of(), profiles.crack(SERVER).fingerprints());
        assertEquals(Map.of(), profiles.observedFingerprints(SERVER));
        assertEquals(SeedProfiles.WorldFingerprint.NONE, profiles.fingerprint(SERVER));
        assertTrue(profiles.fingerprint(SERVER).reliable());
        assertEquals(List.of(), profiles.setAside(SERVER));
    }

    @Test
    void theHashedSeedsAServerSentAreStoredAndBecomeUnreliableFromThree() {
        SeedProfiles profiles = new SeedProfiles(dir);
        profiles.saveFingerprint(SERVER, new SeedProfiles.WorldFingerprint(List.of(-1L, 2L), false));

        assertEquals(new SeedProfiles.WorldFingerprint(List.of(-1L, 2L), false), new SeedProfiles(dir).fingerprint(SERVER));
        assertTrue(new SeedProfiles(dir).fingerprint(SERVER).reliable());
        assertFalse(new SeedProfiles.WorldFingerprint(List.of(-1L, 2L, 3L), false).reliable());
        assertFalse(new SeedProfiles.WorldFingerprint(List.of(-1L), true).reliable());
    }

    @Test
    void setAsideWorldsAreKeptInTheProfileAndTakenBackLatestFirst() {
        SeedProfiles profiles = new SeedProfiles(dir);
        Pin pin = new Pin("p1", "Old village", 0x40A0F0, VanillaDimensions.OVERWORLD, 1, 64, 2, Optional.empty());
        SeedProfiles.SetAsideWorld first = new SeedProfiles.SetAsideWorld(SeedProfiles.SetAsideWorld.Reason.WORLD_CHANGED,
            java.util.OptionalLong.of(-5L), Optional.of(STORED), new SeedProfiles.StoredCrack(List.of(PYRAMID, WRECK), false,
            Optional.of(PILLARS), Map.of(WRECK, -5L), java.util.OptionalLong.empty()), List.of(PYRAMID_SEEN), Map.of(PYRAMID_SEEN, -5L), List.of(pin));
        SeedProfiles.SetAsideWorld second = new SeedProfiles.SetAsideWorld(SeedProfiles.SetAsideWorld.Reason.OTHER_WORLDS,
            java.util.OptionalLong.empty(), Optional.empty(), new SeedProfiles.StoredCrack(List.of(PYRAMID), false), List.of(), Map.of(), List.of());
        profiles.saveCrack(SERVER, CRACK);
        profiles.addSetAside(SERVER, first);
        profiles.addSetAside(SERVER, second);

        assertEquals(List.of(first, second), new SeedProfiles(dir).setAside(SERVER));
        assertEquals(CRACK, new SeedProfiles(dir).crack(SERVER), "the rest of the profile is kept");
        assertEquals(Optional.of(second), profiles.takeLastSetAside(SERVER));
        assertEquals(Optional.of(first), profiles.takeLastSetAside(SERVER));
        assertEquals(Optional.empty(), profiles.takeLastSetAside(SERVER));
        assertEquals(List.of(), new SeedProfiles(dir).setAside(SERVER));
    }

    private Path onlyFile() throws IOException {
        List<Path> files = files();
        assertEquals(1, files.size(), "one profile file: " + files);
        assertTrue(files.getFirst().toString().endsWith(".json"));
        return files.getFirst();
    }

    private List<Path> files() throws IOException {
        try (Stream<Path> list = Files.list(dir)) {
            return list.toList();
        }
    }
}

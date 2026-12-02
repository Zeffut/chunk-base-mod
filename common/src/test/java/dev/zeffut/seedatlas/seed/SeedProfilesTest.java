package dev.zeffut.seedatlas.seed;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
        assertEquals(1, json.get("format").getAsInt());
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
        json.addProperty("format", 3);
        json.add("pins", JsonParser.parseString("[{\"name\":\"base\",\"x\":10,\"z\":-20}]"));
        Files.writeString(file, json.toString());

        profiles.saveSeed(SERVER, new SeedProfiles.StoredSeed(42, SeedSource.MANUAL, SeedState.CONFIRMED));
        profiles.forgetSeed(SERVER);

        JsonObject rewritten = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assertEquals(3, rewritten.get("format").getAsInt());
        assertEquals("base", rewritten.getAsJsonArray("pins").get(0).getAsJsonObject().get("name").getAsString());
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

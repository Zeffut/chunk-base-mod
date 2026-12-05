package dev.zeffut.chunkbasemod.client.seed;

import dev.zeffut.chunkbasemod.crack.CrackProgress;
import dev.zeffut.chunkbasemod.crack.CrackRequirements;
import dev.zeffut.chunkbasemod.crack.CrackState;
import dev.zeffut.chunkbasemod.crack.CrackStatus;
import dev.zeffut.chunkbasemod.crack.StructureObservation.Kind;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * How the seed cracker reads to the player (ticket 33, F11): a percentage per method, what is left to find in plain
 * words, the map's structure names, real plurals, and the technical numbers apart, in the details.
 */
class CrackStatusTextTest {

    /** Four temples (about 36.7 bits, 3.3 short of the 40) and trial chambers; no End pillars. */
    private static final CrackStatus COLLECTING = status(new CrackRequirements(36.7, 4, 8.9, 1, true, false, false),
        Map.of(Kind.DESERT_PYRAMID, 1, Kind.JUNGLE_PYRAMID, 1, Kind.SWAMP_HUT, 1, Kind.IGLOO, 1, Kind.TRIAL_CHAMBERS, 1),
        CrackStatus.Hint.FIND_STRUCTURES);
    /** Twelve lifting structures: the structures method is ready. */
    private static final CrackStatus READY = status(new CrackRequirements(136.0, 12, 17.8, 2, true, false, false),
        Map.of(Kind.DESERT_PYRAMID, 3, Kind.JUNGLE_PYRAMID, 3, Kind.SWAMP_HUT, 3, Kind.IGLOO, 3, Kind.TRIAL_CHAMBERS, 2),
        CrackStatus.Hint.READY);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void defaultLanguage() {
        Languages.reset();
    }

    private static CrackStatus status(CrackRequirements requirements, Map<Kind, Integer> perKind, CrackStatus.Hint hint) {
        Map<Kind, Integer> sorted = new EnumMap<>(Kind.class);
        sorted.putAll(perKind);
        CrackProgress progress = new CrackProgress(CrackState.NEED_MORE_DATA, requirements.liftingBits(), requirements.filterBits(),
            requirements.liftingStructures() + requirements.filterStructures(), 0, 0, requirements.pillarsSeen(),
            requirements.pillarsFit() ? List.of(1234) : List.of());
        return new CrackStatus(progress, sorted, true, false, requirements, hint);
    }

    private static List<String> text(List<CrackStatusText.Line> lines) {
        return lines.stream().map(line -> line.text().getString()).toList();
    }

    @Test
    void aPercentageIsRoundedDown_soOnlyAReadyMethodSays100() {
        assertEquals(0, Wording.percent(0));
        assertEquals(91, Wording.percent(36.7 / 40));
        assertEquals(99, Wording.percent(0.999));
        assertEquals(100, Wording.percent(1));
        assertEquals(100, Wording.percent(3.4), "capped at 100");
        assertEquals(0, Wording.percent(-1));
    }

    @Test
    void oneThingIsSingular_otherCountsArePlural() {
        assertEquals("x.one", Wording.pluralKey("x", 1));
        assertEquals("x.other", Wording.pluralKey("x", 2));
        assertEquals("x.other", Wording.pluralKey("x", 40));
    }

    @Test
    void theStructuresMethodCountsTheLiftingBits_theEndMethodHalfThePillarsAndHalfTheStructures() {
        List<CrackStatusText.Route> collecting = CrackStatusText.routes(COLLECTING);
        assertEquals(2, collecting.size());
        assertEquals(36.7 / 40, collecting.get(0).fraction(), 1e-9);
        assertFalse(collecting.get(0).ready());
        assertEquals(0.5, collecting.get(1).fraction(), 1e-9, "no pillars, enough structures: half way");
        assertFalse(collecting.get(1).ready());

        CrackStatus pillars = status(new CrackRequirements(9.2, 1, 0, 0, true, true, true), Map.of(Kind.IGLOO, 1),
            CrackStatus.Hint.FIND_ANY_STRUCTURES);
        assertEquals(0.5 + 0.5 * 9.2 / 32, CrackStatusText.routes(pillars).get(1).fraction(), 1e-9);

        CrackStatus misread = status(new CrackRequirements(40.0, 4, 0, 0, true, true, false), Map.of(Kind.IGLOO, 4),
            CrackStatus.Hint.READY);
        assertEquals(0.5, CrackStatusText.routes(misread).get(1).fraction(), 1e-9, "misread pillars count for nothing");

        List<CrackStatusText.Route> ready = CrackStatusText.routes(READY);
        assertTrue(ready.get(0).ready());
        assertEquals(1, ready.get(0).fraction(), 1e-9, "136 bits of 40: capped");
    }

    @Test
    void inEnglish_theCrackerSaysWhereEachMethodStandsAndWhatIsLeftToFind() {
        Languages.use("en_us");

        List<CrackStatusText.Route> routes = CrackStatusText.routes(COLLECTING);
        assertEquals("Structures method: 91%", routes.get(0).title().text().getString());
        assertEquals(List.of("Find about 1 more structure among: Desert pyramids, Jungle temples, Swamp huts, Igloos, Shipwrecks"),
            text(routes.get(0).items()));
        assertEquals("End pillars method: 50%", routes.get(1).title().text().getString());
        assertEquals(List.of("Missing: see the pillars of the End's central island", "Structures: enough ✔"), text(routes.get(1).items()));
        assertEquals("Found: Desert pyramid, Jungle temple, Swamp hut, Igloo, Trial chambers",
            CrackStatusText.found(COLLECTING).text().getString());

        assertEquals("Structures method: ready ✔", CrackStatusText.routes(READY).get(0).title().text().getString());
        assertEquals("Found: Desert pyramid ×3, Jungle temple ×3, Swamp hut ×3, Igloo ×3, Trial chambers ×2",
            CrackStatusText.found(READY).text().getString());
    }

    @Test
    void enFrançais_leCrackerParleLeLangageDuJoueur() {
        Languages.use("fr_fr");

        List<CrackStatusText.Route> routes = CrackStatusText.routes(COLLECTING);
        assertEquals("Méthode des structures : 91 %", routes.get(0).title().text().getString());
        assertEquals(List.of("Trouvez encore environ 1 structure parmi : Temples du désert, Temples de la jungle, Cabanes de sorcière, "
            + "Igloos, Épaves"), text(routes.get(0).items()));
        assertEquals("Méthode des piliers de l'End : 50 %", routes.get(1).title().text().getString());
        assertEquals(List.of("Il manque : voir les piliers de l'île centrale de l'End", "Structures : assez ✔"), text(routes.get(1).items()));
        assertEquals("Trouvées : Temple du désert, Temple de la jungle, Cabane de sorcière, Igloo, Chambres des épreuves",
            CrackStatusText.found(COLLECTING).text().getString());

        CrackStatus far = status(new CrackRequirements(9.2, 1, 0, 0, true, false, false), Map.of(Kind.IGLOO, 1),
            CrackStatus.Hint.FIND_STRUCTURES);
        List<CrackStatusText.Route> farRoutes = CrackStatusText.routes(far);
        assertTrue(text(farRoutes.get(0).items()).getFirst().startsWith("Trouvez encore environ 4 structures parmi : "),
            text(farRoutes.get(0).items()).toString());
        assertTrue(text(farRoutes.get(1).items()).contains("Trouvez encore environ 3 structures de tout type"),
            text(farRoutes.get(1).items()).toString());
        assertEquals("Méthode des structures : prête ✔", CrackStatusText.routes(READY).get(0).title().text().getString());
    }

    @Test
    void theTechnicalNumbersStayInTheDetails_neverInWhatThePlayerReadsFirst() {
        for (String language : List.of("en_us", "fr_fr")) {
            Languages.use(language);
            for (CrackStatus status : List.of(COLLECTING, READY)) {
                List<String> shown = new ArrayList<>();
                shown.add(CrackStatusText.title(status).text().getString());
                shown.add(CrackStatusText.found(status).text().getString());
                CrackStatusText.routes(status).forEach(route -> {
                    shown.add(route.title().text().getString());
                    shown.addAll(text(route.items()));
                });
                shown.add(CrackStatusText.hint(status).text().getString());
                for (String line : shown) {
                    for (String jargon : List.of("bits", "lifting", "Lifting", "pillar seed", "Hashed", "(s)", "136", "/ 40")) {
                        assertFalse(line.contains(jargon), language + ": \"" + jargon + "\" in \"" + line + "\"");
                    }
                }
            }
        }
        Languages.use("en_us");
        List<String> details = CrackStatusText.routes(COLLECTING).stream()
            .flatMap(route -> route.details().stream()).map(Component::getString).toList();
        assertTrue(details.contains("Lifting structures: 36.7 / 40 bits"), details.toString());
        assertTrue(details.contains("Structures of any kind: 45.6 / 32 bits"), details.toString());
    }

    @Test
    void inTheChat_eachMethodShowsItsDetailsOnHover() {
        Languages.use("en_us");
        List<CrackStatusText.Line> lines = CrackStatusText.lines(COLLECTING);
        List<String> shown = text(lines);
        assertTrue(shown.contains("Structures method: 91%"), shown.toString());
        CrackStatusText.Line method = lines.stream().filter(line -> line.text().getString().equals("Structures method: 91%"))
            .findFirst().orElseThrow();
        assertTrue(method.text().getStyle().getHoverEvent() instanceof HoverEvent.ShowText show
            && show.value().getString().contains("36.7 / 40 bits"), "details on hover: " + method.text().getStyle());
    }
}

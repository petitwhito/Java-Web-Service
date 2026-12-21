package fr.epita.assistants.jws.domain.service;

import fr.epita.assistants.jws.data.model.GameModel;
import fr.epita.assistants.jws.data.model.PlayerModel;
import fr.epita.assistants.jws.data.repository.GameRepository;
import fr.epita.assistants.jws.data.repository.PlayerRepository;
import io.quarkus.hibernate.orm.panache.PanacheQuery;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Regression tests for GameService.Explode: destroying a wall above or below
 * the bomb must only replace that wall cell, not overwrite the rest of the
 * row with the tail of the bomb's own row.
 *
 * Maps are given RLE-encoded, as stored in GameModel.game_map, and Explode
 * re-encodes them before returning. The bomb is at (posX=3, posY=1).
 */
class GameServiceExplodeTest {

    private static class FakeGameRepository extends GameRepository {
        private final GameModel game;

        FakeGameRepository(GameModel game) {
            this.game = game;
        }

        @Override
        public GameModel findById(Long id) {
            return game;
        }
    }

    private static class FakePlayerRepository extends PlayerRepository {
        private final List<PlayerModel> players;

        FakePlayerRepository(List<PlayerModel> players) {
            this.players = players;
        }

        @Override
        @SuppressWarnings("unchecked")
        public PanacheQuery<PlayerModel> find(String query, Object... params) {
            return (PanacheQuery<PlayerModel>) Proxy.newProxyInstance(
                    getClass().getClassLoader(),
                    new Class<?>[]{PanacheQuery.class},
                    (proxy, method, args) -> {
                        if (method.getName().equals("list")) {
                            return players;
                        }
                        throw new UnsupportedOperationException(method.getName());
                    });
        }
    }

    private static PlayerModel player(int posX, int posY) {
        PlayerModel pm = new PlayerModel();
        pm.posX = posX;
        pm.posY = posY;
        pm.lives = 3;
        return pm;
    }

    /** Runs Explode on a 3-row RLE map with the bomb at (3, 1). */
    private static List<String> explode(String rowAbove, String bombRow, String rowBelow) {
        GameModel gm = new GameModel();
        gm.state = "RUNNING";
        gm.game_map = new ArrayList<>(List.of(rowAbove, bombRow, rowBelow));

        GameService service = new GameService();
        service.Gamerepo = new FakeGameRepository(gm);
        // Two living players away from the blast cross, so the game stays RUNNING.
        service.Playerrepo = new FakePlayerRepository(List.of(player(0, 0), player(6, 2)));

        service.Explode(1L, 1L, 3, 1);
        return gm.game_map;
    }

    @Test
    void wallBelowBombKeepsRestOfItsRow() {
        // Decoded: GGGGGGG / MMMBGGG / GGGWMMM
        // Only the W below the bomb becomes G: GGGWMMM -> GGGGMMM ("4G3M").
        List<String> map = explode("7G", "3M1B3G", "3G1W3M");
        assertEquals("4G3M", map.get(2));
    }

    @Test
    void wallAboveBombKeepsRestOfItsRow() {
        // Decoded: GGGWMMM / MMMBGGG / GGGGGGG
        // Only the W above the bomb becomes G: GGGWMMM -> GGGGMMM ("4G3M").
        List<String> map = explode("3G1W3M", "3M1B3G", "7G");
        assertEquals("4G3M", map.get(0));
    }

    @Test
    void wallsLeftAndRightOfBombAreDestroyed() {
        // Decoded bomb row: MMWBWMM -> MMGGGMM ("2M3G2M") once the bomb cell
        // itself is also turned back to G.
        List<String> map = explode("7G", "2M1W1B1W2M", "7G");
        assertEquals("2M3G2M", map.get(1));
    }

    @Test
    void nonWallCellsAboveAndBelowAreUntouched() {
        // Decoded: MMMMMMM / MMMBGGG / MMMMMMM — no W in the blast cross.
        List<String> map = explode("7M", "3M1B3G", "7M");
        assertEquals("7M", map.get(0));
        assertEquals("7M", map.get(2));
    }
}

package io.quarkusdroneshop.web.infrastructure;

import io.quarkusdroneshop.domain.OrderStatus;
import io.quarkusdroneshop.web.domain.DashboardUpdate;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BoardSnapshotTest {

    private static DashboardUpdate update(String item, OrderStatus status, String stage) {
        return new DashboardUpdate("o1", item, "a", "QDC_A101", status, null, stage, null, null, null, null, null);
    }

    @Test
    void keepsTheLatestStateAndKnownFields() {
        BoardSnapshot board = new BoardSnapshot();
        board.record(update("i1", OrderStatus.IN_PROGRESS, "ASSEMBLY"), 0);
        board.record(update("i1", OrderStatus.IN_PROGRESS, null), 1);
        assertEquals(1, board.recent(2).size());
        assertEquals("ASSEMBLY", board.recent(2).get(0).stage);
    }

    @Test
    void forgetsFinishedOrdersSoonAndLimitsTheSize() {
        BoardSnapshot board = new BoardSnapshot();
        board.record(update("done", OrderStatus.FULFILLED, null), 0);
        board.record(update("active", OrderStatus.IN_PROGRESS, null), 0);
        assertEquals(1, board.recent(BoardSnapshot.DONE.toMillis() + 1).size());
        for (int i = 0; i < BoardSnapshot.MAX + 5; i++) {
            board.record(update("n" + i, OrderStatus.IN_PROGRESS, null), 1);
        }
        assertEquals(BoardSnapshot.MAX, board.recent(2).size());
    }
}

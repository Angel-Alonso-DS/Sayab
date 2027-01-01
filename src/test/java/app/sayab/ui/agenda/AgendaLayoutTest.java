package app.sayab.ui.agenda;

import static app.sayab.ui.agenda.AgendaLayout.DAY_START;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.clinic.Appointments;
import app.sayab.clinic.Appointments.Status;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/** P6-10: the geometry of the agenda, without drawing anything. */
class AgendaLayoutTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 21);
    private long ids;

    private Appointments.Appointment at(int day, int hour, int minute, Status status) {
        LocalDateTime start = MONDAY.plusDays(day).atTime(hour, minute);
        return new Appointments.Appointment(++ids, 1, start, start.plusMinutes(50), status);
    }

    private static AgendaLayout.Block block(AgendaLayout.Grid grid, long id) {
        return grid.blocks().stream().filter(b -> b.appointment().id() == id).findFirst()
                .orElseThrow();
    }

    @Test
    void positionAndHeightFollowTheTime() {
        AgendaLayout.Grid grid =
                AgendaLayout.layout(List.of(at(2, 9, 30, Status.PENDING)), MONDAY, 7);

        AgendaLayout.Block block = grid.blocks().getFirst();
        assertEquals(2, block.day());
        assertEquals(7 * 60, grid.startMinute());
        assertEquals(20 * 60, grid.endMinute());
        assertEquals(150 * 2.0, grid.y(block.startMinute(), 2.0));
        assertEquals(50 * 2.0, grid.height(block, 2.0));
        assertEquals(1.0, block.width());
    }

    @Test
    void touchingAppointmentsKeepTheWholeWidth() {
        AgendaLayout.Grid grid = AgendaLayout.layout(
                List.of(at(0, 9, 0, Status.PENDING), at(0, 9, 50, Status.DONE)), MONDAY, 7);

        assertEquals(1.0, block(grid, 1).width());
        assertEquals(1.0, block(grid, 2).width());
        assertEquals(block(grid, 1).endMinute(), block(grid, 2).startMinute());
    }

    @Test
    void aCancelledOneOverAnotherIsANarrowStripAtTheSide() {
        AgendaLayout.Grid grid = AgendaLayout.layout(
                List.of(at(0, 9, 0, Status.CANCELLED), at(0, 9, 0, Status.PENDING),
                        at(0, 9, 30, Status.CANCELLED), at(1, 9, 0, Status.CANCELLED)),
                MONDAY, 7);

        assertEquals(0.8, block(grid, 2).width(), 1e-9);
        assertEquals(0.8, block(grid, 1).left(), 1e-9);
        // Two cancelled ones at once share the strip.
        assertEquals(0.1, block(grid, 1).width(), 1e-9);
        assertEquals(0.9, block(grid, 3).left(), 1e-9);
        // Alone, it has the whole column.
        assertEquals(1.0, block(grid, 4).width(), 1e-9);
    }

    @Test
    void theRangeGrowsToShowWhatIsOutside() {
        AgendaLayout.Grid grid = AgendaLayout.layout(
                List.of(at(0, 6, 30, Status.PENDING), at(0, 20, 30, Status.PENDING)),
                MONDAY, 7);

        assertEquals(6 * 60, grid.startMinute());
        assertEquals(22 * 60, grid.endMinute());
    }

    @Test
    void daysOutsideTheViewAreLeftOut() {
        assertEquals(0, AgendaLayout.layout(
                List.of(at(1, 9, 0, Status.PENDING)), MONDAY, 1).blocks().size());
    }

    @Test
    void aClickGivesTheTimeRoundedDownToTenMinutes() {
        AgendaLayout.Grid grid = AgendaLayout.layout(List.of(), MONDAY, 7);

        // 9:47 is 167 minutes after 7:00.
        assertEquals(MONDAY.plusDays(3).atTime(9, 40), grid.slotAt(3, 167 * 1.2, 1.2));
        assertEquals(MONDAY.atTime(7, 0), grid.slotAt(0, -5, 1.2));
        assertEquals(MONDAY.atTime(19, 50), grid.slotAt(0, 100_000, 1.2));
    }

    @Test
    void itOpensAtTheCurrentTimeOrTheFirstAppointment() {
        AgendaLayout.Grid grid = AgendaLayout.layout(
                List.of(at(3, 11, 0, Status.PENDING), at(1, 16, 0, Status.PENDING)),
                MONDAY, 7);

        // The first appointment is Tuesday at 16:00 or Thursday at 11:00: 11:00 is earlier.
        assertEquals(11 * 60, grid.openingMinute(MONDAY.plusDays(2).atTime(13, 0)));
        assertEquals(9 * 60, grid.openingMinute(MONDAY.plusDays(2).atTime(9, 0)));
        assertEquals(11 * 60, grid.openingMinute(MONDAY.plusWeeks(3).atTime(9, 0)));
        assertEquals(DAY_START, AgendaLayout.layout(List.of(), MONDAY, 7)
                .openingMinute(MONDAY.plusWeeks(3).atTime(9, 0)));
    }

    @Test
    void itLeavesAMarginAndNeverCutsABlockAtTheTop() {
        AgendaLayout.Grid grid = AgendaLayout.layout(
                List.of(at(1, 11, 0, Status.PENDING), at(2, 16, 0, Status.PENDING),
                        at(3, 16, 30, Status.PENDING)),
                MONDAY, 7);

        // 11:00 is 288 px down; 20 px of margin above it.
        assertEquals(268, grid.openingTop(11 * 60, 20, 400, 1.2));
        // The end of the grid stops the scroll at 936 - 200, inside the blocks of 16:00 and
        // 16:30 (648 to 744 px): it goes up until neither is cut.
        double top = grid.openingTop(20 * 60, 20, 200, 1.2);
        assertTrue(grid.blocks().stream().allMatch(block -> {
            double from = grid.y(block.startMinute(), 1.2);
            return top <= from || top >= from + grid.height(block, 1.2);
        }), Double.toString(top));
    }
}

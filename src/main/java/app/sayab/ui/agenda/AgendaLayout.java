package app.sayab.ui.agenda;

import app.sayab.clinic.Appointments;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Where each appointment goes in the grid (design §5). Pure geometry: minutes of the day going
 * down, fractions of a day column going across.
 *
 * <p>Intervals are half open, so appointments that touch do not overlap. A cancelled one takes
 * no time: if others do, it is drawn as a narrow strip at the right.
 */
public final class AgendaLayout {

    public static final int DAY_START = 7 * 60;
    public static final int DAY_END = 20 * 60;
    public static final int SNAP = 10;
    static final double STRIP = 0.2;

    /** {@code day} counts from the first one shown; {@code left} and {@code width} are 0 to 1. */
    public record Block(Appointments.Appointment appointment, int day, int startMinute,
            int endMinute, double left, double width) {
    }

    public record Grid(LocalDate firstDay, int days, int startMinute, int endMinute,
            List<Block> blocks) {

        public double y(int minute, double pixelsPerMinute) {
            return (minute - startMinute) * pixelsPerMinute;
        }

        public double height(Block block, double pixelsPerMinute) {
            return (block.endMinute() - block.startMinute()) * pixelsPerMinute;
        }

        /** The time of a click in the empty part of a day, rounded down to 10 minutes. */
        public LocalDateTime slotAt(int day, double y, double pixelsPerMinute) {
            int minute = startMinute + (int) Math.floor(y / pixelsPerMinute / SNAP) * SNAP;
            minute = Math.max(startMinute, Math.min(minute, endMinute - SNAP));
            return firstDay.plusDays(day).atStartOfDay().plusMinutes(minute);
        }

        /** Where to scroll on opening: now if it is shown, else the first appointment. */
        public int openingMinute(LocalDateTime now) {
            long day = ChronoUnit.DAYS.between(firstDay, now.toLocalDate());
            if (day >= 0 && day < days) {
                int minute = minuteOf(now.toLocalTime());
                return Math.max(startMinute, Math.min(minute, endMinute));
            }
            return blocks.stream().mapToInt(Block::startMinute).min().orElse(startMinute);
        }
    }

    private AgendaLayout() {
    }

    /** The grid shows 7:00 to 20:00, and more if an appointment is outside. */
    public static Grid layout(List<Appointments.Appointment> appointments, LocalDate firstDay,
            int days) {
        record Timed(Appointments.Appointment appointment, int day, int start, int end) {

            boolean overlaps(Timed other) {
                return day == other.day && start < other.end && other.start < end;
            }

            boolean cancelled() {
                return appointment.status() == Appointments.Status.CANCELLED;
            }
        }
        List<Timed> shown = new ArrayList<>();
        int first = DAY_START;
        int last = DAY_END;
        for (Appointments.Appointment appointment : appointments) {
            int day = (int) ChronoUnit.DAYS.between(firstDay, appointment.start().toLocalDate());
            if (day < 0 || day >= days) {
                continue;
            }
            int start = minuteOf(appointment.start().toLocalTime());
            // One that goes past midnight is cut there.
            int end = appointment.end().toLocalDate().equals(appointment.start().toLocalDate())
                    ? minuteOf(appointment.end().toLocalTime()) : 24 * 60;
            shown.add(new Timed(appointment, day, start, end));
            first = Math.min(first, start / 60 * 60);
            last = Math.max(last, (end + 59) / 60 * 60);
        }
        shown.sort(Comparator.comparingInt(Timed::day).thenComparingInt(Timed::start)
                .thenComparingLong(t -> t.appointment().id()));

        List<Block> blocks = new ArrayList<>();
        List<Timed> active = shown.stream().filter(t -> !t.cancelled()).toList();
        List<Timed> cancelled = shown.stream().filter(Timed::cancelled).toList();
        List<Timed> strips = cancelled.stream()
                .filter(c -> active.stream().anyMatch(c::overlaps))
                .toList();
        for (Timed one : active) {
            double width = strips.stream().anyMatch(one::overlaps) ? 1 - STRIP : 1;
            blocks.add(new Block(one.appointment(), one.day(), one.start(), one.end(), 0, width));
        }
        // Cancelled ones share their zone in lanes when they overlap each other.
        for (boolean narrow : new boolean[] {true, false}) {
            List<Timed> group = narrow ? strips
                    : cancelled.stream().filter(c -> !strips.contains(c)).toList();
            List<List<Timed>> lanes = new ArrayList<>();
            for (Timed one : group) {
                lanes.stream()
                        .filter(lane -> lane.stream().noneMatch(one::overlaps))
                        .findFirst()
                        .orElseGet(() -> {
                            List<Timed> lane = new ArrayList<>();
                            lanes.add(lane);
                            return lane;
                        })
                        .add(one);
            }
            double zone = narrow ? STRIP : 1;
            double from = narrow ? 1 - STRIP : 0;
            for (int lane = 0; lane < lanes.size(); lane++) {
                for (Timed one : lanes.get(lane)) {
                    blocks.add(new Block(one.appointment(), one.day(), one.start(), one.end(),
                            from + zone * lane / lanes.size(), zone / lanes.size()));
                }
            }
        }
        return new Grid(firstDay, days, first, last, List.copyOf(blocks));
    }

    private static int minuteOf(LocalTime time) {
        return time.getHour() * 60 + time.getMinute();
    }
}

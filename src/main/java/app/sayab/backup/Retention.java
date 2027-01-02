package app.sayab.backup;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Which backups of the chosen folder are kept (D-034): the latest of each of the last 7 days
 * that have one, and the latest of each of the last 12 calendar months.
 */
final class Retention {

    static final int DAYS = 7;
    static final int MONTHS = 12;

    /** {@code withDocuments} for a version 2 one, which may hold the only copy of some. */
    record Dated(Path file, Instant created, boolean withDocuments) {
    }

    private Retention() {
    }

    static Set<Path> keep(List<Dated> backups, LocalDate today, ZoneId zone) {
        List<Dated> newestFirst = backups.stream()
                .sorted(Comparator.comparing(Dated::created)
                        .thenComparing(dated -> dated.file().getFileName().toString())
                        .reversed())
                .toList();
        YearMonth oldestMonth = YearMonth.from(today).minusMonths(MONTHS - 1);
        Set<LocalDate> days = new HashSet<>();
        Set<YearMonth> months = new HashSet<>();
        Set<Path> kept = new HashSet<>();
        for (Dated backup : newestFirst) {
            LocalDate day = LocalDate.ofInstant(backup.created(), zone);
            if (days.size() < DAYS && days.add(day)) {
                kept.add(backup.file());
            }
            YearMonth month = YearMonth.from(day);
            if (!month.isBefore(oldestMonth) && months.add(month)) {
                kept.add(backup.file());
            }
        }
        return kept;
    }
}

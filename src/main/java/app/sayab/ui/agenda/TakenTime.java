package app.sayab.ui.agenda;

import app.sayab.clinic.Appointments;
import app.sayab.clinic.ClinicException;
import app.sayab.ui.AppContext;
import app.sayab.ui.Messages;
import app.sayab.ui.common.Formats;
import app.sayab.ui.common.Labels;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

/**
 * Says on screen which appointment is in the way. Only there: the name never goes into an
 * exception, so it cannot reach the log.
 */
final class TakenTime {

    private TakenTime() {
    }

    static void explain(AppContext context, Throwable failure,
            Callable<Optional<Appointments.Appointment>> conflict, Consumer<String> say) {
        if (!(failure instanceof ClinicException.SlotTaken)) {
            say.accept(Messages.of(failure));
            return;
        }
        context.worker().run(() -> conflict.call()
                .map(other -> "Ese horario se cruza con la cita de "
                        + Labels.name(context.clinic().patients().find(other.patientId()).data())
                        + " (" + Formats.time(other.start()) + " a " + Formats.time(other.end())
                        + "). Elija otra hora.")
                .orElse(Messages.of(failure)),
                say, error -> say.accept(Messages.of(failure)));
    }
}

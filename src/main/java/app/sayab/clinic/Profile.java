package app.sayab.clinic;

import java.util.Optional;

/** The doctor's profile and the settings (RQ-12, RQ-20). */
public final class Profile {

    /** Name and professional licence, as they are copied into the notes she signs. */
    public record Doctor(String name, String licence) {
    }

    private final Store store;

    Profile(Store store) {
        this.store = store;
    }

    public Optional<Doctor> doctor() {
        return store.read(() -> store.optional(
                "SELECT nombre, cedula_profesional FROM usuario",
                result -> new Doctor(result.getString(1), result.getString(2))));
    }

    /** Has to happen before anything that is written to the audit log. */
    public void createDoctor(Doctor doctor) {
        require(doctor);
        store.transaction(() -> {
            if (doctor().isPresent()) {
                throw new ClinicException.NotAllowed("El perfil ya existe.");
            }
            return store.update("INSERT INTO usuario (id, nombre, cedula_profesional, creado_en)"
                    + " VALUES (1, ?, ?, ?)",
                    doctor.name().strip(), doctor.licence().strip(), store.now());
        });
    }

    /** Logs {@code editar_perfil} if the name or the licence changed (D-028). */
    public void updateDoctor(Doctor doctor) {
        require(doctor);
        store.transaction(() -> {
            Doctor current = doctor().orElseThrow(ClinicException.ProfileRequired::new);
            Doctor changed = new Doctor(doctor.name().strip(), doctor.licence().strip());
            if (current.equals(changed)) {
                return null;
            }
            store.update("UPDATE usuario SET nombre = ?, cedula_profesional = ?,"
                    + " actualizado_en = ?", changed.name(), changed.licence(), store.now());
            store.audit("editar_perfil", store.instant());
            return null;
        });
    }

    public int appointmentMinutes() {
        return store.read(() -> store.one("SELECT duracion_cita_min FROM configuracion",
                result -> result.getInt(1)));
    }

    /** Applies to the appointments scheduled from now on. */
    public void setAppointmentMinutes(int minutes) {
        if (minutes <= 0) {
            throw new ClinicException.MissingData("La duración debe ser mayor que cero.");
        }
        store.transaction(() -> store.update(
                "UPDATE configuracion SET duracion_cita_min = ?", minutes));
    }

    private static void require(Doctor doctor) {
        if (doctor.name() == null || doctor.name().isBlank()
                || doctor.licence() == null || doctor.licence().isBlank()) {
            throw new ClinicException.MissingData("Faltan el nombre o la cédula profesional.");
        }
    }
}

package app.sayab.ui.common;

import app.sayab.clinic.Appointments;
import app.sayab.clinic.Patients;
import java.time.LocalDate;
import java.time.Period;

/** The Spanish names of the values of the data layer. */
public final class Labels {

    private Labels() {
    }

    public static String status(Appointments.Status status) {
        return switch (status) {
            case PENDING -> "Pendiente";
            case DONE -> "Realizada";
            case MISSED -> "No se presentó";
            case CANCELLED -> "Cancelada";
        };
    }

    public static String state(Patients.State state) {
        return switch (state) {
            case INCOMPLETE -> "Datos incompletos";
            case ACTIVE -> "Activo";
            case ARCHIVED -> "Archivado";
        };
    }

    public static String sex(Patients.Sex sex) {
        return sex == null ? "" : switch (sex) {
            case F -> "Femenino";
            case M -> "Masculino";
            case O -> "Otro";
        };
    }

    public static String bloodGroup(Patients.BloodGroup group) {
        if (group == null) {
            return "";
        }
        return group == Patients.BloodGroup.UNKNOWN ? "Desconocido" : group.code();
    }

    /** In whole years; a dash if the date of birth is not known. */
    public static String age(LocalDate birth, LocalDate today) {
        return birth == null ? "—" : Integer.toString(Period.between(birth, today).getYears());
    }

    /** Surnames first, as the list is sorted. */
    public static String name(Patients.Data data) {
        StringBuilder name = new StringBuilder();
        for (String part : new String[] {data.paternalSurname(), data.maternalSurname()}) {
            if (part != null) {
                name.append(part).append(' ');
            }
        }
        if (name.isEmpty()) {
            return data.givenNames();
        }
        return name.toString().strip() + ", " + data.givenNames();
    }
}

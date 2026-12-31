package app.sayab.ui;

import app.sayab.clinic.Patients;
import app.sayab.clinic.Profile;
import app.sayab.ui.agenda.AgendaDialogs;
import app.sayab.ui.agenda.AgendaModel;
import app.sayab.ui.agenda.AgendaView;
import app.sayab.ui.agenda.DetailModel;
import app.sayab.ui.agenda.ScheduleModel;
import app.sayab.ui.common.Overlay;
import app.sayab.ui.common.Widgets;
import app.sayab.ui.home.HomeModel;
import app.sayab.ui.home.HomeView;
import app.sayab.ui.patients.PatientFormModel;
import app.sayab.ui.patients.PatientRecordModel;
import app.sayab.ui.patients.PatientViews;
import app.sayab.ui.patients.PatientsModel;
import java.time.LocalDateTime;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** The menu, the header and the page in sight (design §2). */
public final class MainView {

    private final AppContext context;
    private final SessionController controller;
    private final Overlay overlay = new Overlay();
    private final Label title = Widgets.label("", "titulo");
    private final Label doctor = Widgets.label("", "secundario");
    private final StackPane content = new StackPane();
    private final Button home;
    private final Button patients;
    private final Button agenda;
    private final PatientsModel list;
    private final AgendaModel week;
    private final StackPane root;
    /** The unsaved work of the page, to give back when a dialog closes. */
    private Unsaved pageWork;
    private Runnable reload = () -> { };

    MainView(AppContext context, SessionController controller) {
        this.context = context;
        this.controller = controller;
        this.list = new PatientsModel(context);
        this.week = new AgendaModel(context);
        home = Widgets.button("Inicio", () -> leave(this::showHome));
        patients = Widgets.button("Pacientes", () -> leave(this::showPatients));
        agenda = Widgets.button("Agenda", () -> leave(this::showAgenda));
        Button profile = Widgets.button("Perfil (Próximamente)", () -> { });
        Button settings = Widgets.button("Configuración (Próximamente)", () -> { });
        profile.setDisable(true);
        settings.setDisable(true);
        Region space = new Region();
        VBox.setVgrow(space, Priority.ALWAYS);
        VBox menu = new VBox(6, Widgets.label("Sayab", "marca"), home, patients, agenda, space,
                profile, settings,
                Widgets.button("Cerrar sesión", controller::requestLogout));
        menu.getStyleClass().add("menu");
        menu.setMinWidth(Region.USE_PREF_SIZE);

        ProgressIndicator busy = new ProgressIndicator();
        busy.setMaxSize(24, 24);
        busy.visibleProperty().bind(context.worker().busyProperty());
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox header = new HBox(12, title, gap, busy, doctor);
        header.getStyleClass().add("encabezado");

        Label notice = Widgets.bound(controller.noticeProperty());
        HBox banner = new HBox(12, notice,
                Widgets.button("Entendido", () -> controller.noticeProperty().set(null)));
        banner.getStyleClass().add("aviso");
        banner.visibleProperty().bind(notice.visibleProperty());
        banner.managedProperty().bind(notice.visibleProperty());

        VBox center = new VBox(8, header, banner, content);
        VBox.setVgrow(content, Priority.ALWAYS);
        content.getStyleClass().add("contenido");
        BorderPane frame = new BorderPane(center);
        frame.setLeft(menu);
        frame.disableProperty().bind(overlay.node().visibleProperty());
        root = new StackPane(frame, overlay.node());

        context.worker().run(() -> context.clinic().profile().doctor()
                .map(Profile.Doctor::name).orElse(""), doctor::setText, error -> { });
        // A backup made while locked may change what home says.
        controller.backingUpProperty().addListener((observed, old, now) -> {
            if (!now) {
                reload.run();
            }
        });
        showHome();
    }

    Node node() {
        return root;
    }

    public Overlay overlay() {
        return overlay;
    }

    // Leaving a page with data typed in it asks first.
    private void leave(Runnable go) {
        if (pageWork != null && pageWork.dirty()) {
            overlay.ask("Hay datos sin guardar", "Si sale de aquí se pierden.",
                    new Overlay.Choice("Volver", () -> { }),
                    new Overlay.Choice("Descartar", go));
        } else {
            go.run();
        }
    }

    private void page(String name, Button active, Node node) {
        title.setText(name);
        for (Button button : new Button[] {home, patients, agenda}) {
            button.getStyleClass().remove("activo");
        }
        active.getStyleClass().add("activo");
        content.getChildren().setAll(node);
        work(null);
        pageWork = null;
        reload = () -> { };
    }

    private void work(Unsaved current) {
        pageWork = current;
        controller.unsaved(current);
    }

    public void showHome() {
        HomeModel model = new HomeModel(context);
        page("Inicio", home, HomeView.of(model, this::showDetail, this::showRecord));
        reload = model::load;
        model.load();
    }

    public void showPatients() {
        page("Pacientes", patients,
                PatientViews.list(list, this::showRecord, this::showRegistration));
        reload = list::load;
        list.load();
    }

    public void showRegistration() {
        PatientFormModel model = new PatientFormModel(context, id -> showRecord(id));
        page("Registrar paciente", patients, PatientViews.form(model,
                context.worker().busyProperty(), overlay, () -> leave(this::showPatients)));
        work(model);
    }

    public void showRecord(long id) {
        PatientRecordModel model = new PatientRecordModel(context, id);
        page("Expediente", patients, PatientViews.record(model,
                context.worker().busyProperty(), overlay, this::showCompletion, this::showPatients));
        reload = model::load;
        model.load();
    }

    public void showCompletion(Patients.Patient incomplete) {
        PatientFormModel model = new PatientFormModel(context, incomplete, this::showRecord);
        page("Completar datos", patients, PatientViews.form(model,
                context.worker().busyProperty(), overlay,
                () -> leave(() -> showRecord(incomplete.id()))));
        work(model);
    }

    public void showAgenda() {
        page("Agenda", agenda, new AgendaView(week, this::showSchedule, this::showDetail).node());
        reload = week::load;
        week.load();
    }

    public void showSchedule(LocalDateTime start) {
        Unsaved before = pageWork;
        Runnable close = () -> {
            overlay.close();
            work(before);
        };
        ScheduleModel model = new ScheduleModel(context, start, () -> {
            close.run();
            reload.run();
        });
        AgendaDialogs.schedule(model, overlay, context.worker().busyProperty(), close);
        work(model);
    }

    public void showDetail(long appointmentId) {
        Runnable close = () -> {
            overlay.close();
            reload.run();
        };
        DetailModel model = new DetailModel(context, appointmentId, close);
        AgendaDialogs.detail(model, overlay, context.worker().busyProperty(), close);
        model.load();
    }
}

package rikka.shizuku.server;

public class ServerConstants {

    public static final int MANAGER_APP_NOT_FOUND = 50;

    // Windows Mobile: diubah. Aplikasi Windows Mobile (:app) berperan sebagai manager, jadi
    // MANAGER_APPLICATION_ID harus sama dengan applicationId di app/build.gradle.kts.
    // Nama izin memakai awalan applicationId yang sama agar tidak bentrok dengan Shizuku asli.
    // Nilai yang sama juga ada di BinderSender, ServiceStarter, ShizukuProvider, dan manifest provider.
    public static final String PERMISSION = "com.aistudio.fluentdesktop.qvxkmr.permission.API_V23";
    public static final String MANAGER_APPLICATION_ID = "com.aistudio.fluentdesktop.qvxkmr";
    public static final String REQUEST_PERMISSION_ACTION = MANAGER_APPLICATION_ID + ".intent.action.REQUEST_PERMISSION";

    public static final int BINDER_TRANSACTION_getApplications = 10001;
}

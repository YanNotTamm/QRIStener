# Preserve Android components registered in AndroidManifest.xml and WorkManager
-keep public class com.yannottamm.listener.GoBizNotificationListenerService {
    public <init>();
}
-keep public class com.yannottamm.listener.KeepAliveService {
    public <init>();
}
-keep public class com.yannottamm.listener.BootReceiver {
    public <init>();
}
-keep public class com.yannottamm.listener.PaymentUploadWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Preserve org.json classes used in API payload serialization/parsing
-keep class org.json.** { *; }

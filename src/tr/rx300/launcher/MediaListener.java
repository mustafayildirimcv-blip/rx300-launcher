package tr.rx300.launcher;

/**
 * Boş bildirim dinleyicisi: sadece çalan müziğin bilgisine (MediaSession) erişim izni için.
 * İzin: adb shell cmd notification allow_listener tr.rx300.launcher/tr.rx300.launcher.MediaListener
 */
public class MediaListener extends android.service.notification.NotificationListenerService {
}

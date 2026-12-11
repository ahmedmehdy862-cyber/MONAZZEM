import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.FileWriter;
import java.io.IOException;
import java.time.LocalTime;

/**
 * Probe: can a JVM process with no window add a tray icon and post a visible notification?
 * Writes the same lines to stdout and to the log file passed as args[0] (so a
 * Task Scheduler launch, which has no console, still leaves evidence).
 */
public class TrayProbe {

    private static FileWriter file;

    private static void log(String line) {
        System.out.println(line);
        System.out.flush();
        if (file != null) {
            try {
                file.write(line + "\n");
                file.flush();
            } catch (IOException ignored) {
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            try {
                file = new FileWriter(args[0]);
            } catch (IOException ignored) {
            }
        }
        log("java.version=" + System.getProperty("java.version"));
        log("os=" + System.getProperty("os.name") + " " + System.getProperty("os.version"));
        log("HEADLESS=" + GraphicsEnvironment.isHeadless());
        log("USER=" + System.getProperty("user.name"));
        log("time=" + LocalTime.now());

        boolean supported = SystemTray.isSupported();
        log("TRAY_SUPPORTED=" + supported);
        if (!supported) {
            log("NOTE=system tray not supported in this session");
            log("DONE");
            if (file != null) file.close();
            return;
        }

        SystemTray tray = SystemTray.getSystemTray();
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        g2.setColor(new Color(0x16, 0xB8, 0xA6));
        g2.fillRect(0, 0, 16, 16);
        g2.dispose();

        TrayIcon icon = new TrayIcon(img, "Monazzem probe");
        icon.setImageAutoSize(true);
        tray.add(icon);
        log("ICON_ADDED=true");

        for (int i = 1; i <= 3; i++) {
            icon.displayMessage("Monazzem probe " + i, "windowless notification " + LocalTime.now(), TrayIcon.MessageType.NONE);
            log("DISPLAY_MESSAGE_SENT=" + i);
            Thread.sleep(4000);
        }

        tray.remove(icon);
        log("ICON_REMOVED=true");
        log("DONE");
        if (file != null) file.close();
    }
}

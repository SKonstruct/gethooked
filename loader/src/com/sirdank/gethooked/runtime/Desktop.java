package com.sirdank.gethooked.runtime;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Map;

/**
 * The game's window and the notifications of the computer. Text from other players only ever travels as an argument or an
 * environment variable, never as part of a script.
 */
final class Desktop {
    private static final int GLFW_FOCUSED = 0x00020001;
    private static final long PAUSE = 2_000_000_000L;

    private static final String MAC = "on run argv\ndisplay notification (item 2 of argv) with title (item 1 of argv)\nend run";
    private static final String WINDOWS = "Add-Type -AssemblyName System.Windows.Forms, System.Drawing; $n = New-Object System.Windows.Forms.NotifyIcon; "
        + "$n.Icon = [System.Drawing.SystemIcons]::Information; $n.Visible = $true; "
        + "$n.ShowBalloonTip(5000, $env:GETHOOKED_TITLE, $env:GETHOOKED_TEXT, 'None'); Start-Sleep -Seconds 6; $n.Dispose()";

    private final MethodHandle window, attribute;
    private final List<String> program;
    private volatile long last = System.nanoTime() - PAUSE;

    /** Fails with a reason where there is no window of GLFW or no way to notify. */
    Desktop(ClassLoader game, String os) throws ReflectiveOperationException {
        String s = os.toLowerCase(java.util.Locale.ROOT);
        if (System.getProperty("java.vendor", "").contains("Android") || System.getenv("ANDROID_ROOT") != null) throw new ReflectiveOperationException("no desktop on this device");
        program = s.contains("mac") ? List.of("/usr/bin/osascript", "-e", MAC) : s.contains("win") ? List.of("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", WINDOWS)
            : s.contains("linux") ? List.of("notify-send", "--app-name=Spiral Knights", "--") : null;
        if (program == null) throw new ReflectiveOperationException("no desktop on " + os);
        Class<?> glfw = Class.forName("org.lwjgl.glfw.GLFW", false, game);
        window = MethodHandles.publicLookup().findStatic(glfw, "glfwGetCurrentContext", MethodType.methodType(long.class));
        attribute = MethodHandles.publicLookup().findStatic(glfw, "glfwGetWindowAttrib", MethodType.methodType(int.class, long.class, int.class));
    }

    /** Main thread only, as GLFW wants it. */
    boolean focused() throws Throwable {
        long w = (long) window.invokeExact();
        return w != 0 && (int) attribute.invokeExact(w, GLFW_FOCUSED) != 0;
    }

    void alert(String title, String text) {
        long now = System.nanoTime();
        if (now - last < PAUSE) return;
        last = now;
        Thread t = new Thread(() -> {
            try {
                Process p = command(clean(title, 64), clean(text, 240)).start();
                if (!p.waitFor(15, java.util.concurrent.TimeUnit.SECONDS)) p.destroy();
            } catch (java.io.IOException e) {
                GetHooked.log("no notification: " + e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "gethooked-alert");
        t.setDaemon(true);
        t.start();
    }

    ProcessBuilder command(String title, String text) {
        List<String> all = new java.util.ArrayList<>(program);
        ProcessBuilder b = new ProcessBuilder(all).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
        if (program.getFirst().startsWith("powershell")) b.environment().putAll(Map.of("GETHOOKED_TITLE", title, "GETHOOKED_TEXT", text));
        // notify-send reads the text as markup
        else if (program.getFirst().equals("notify-send")) all.addAll(List.of(title, text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")));
        else all.addAll(List.of(title, text));
        return b;
    }

    /** One line of what can be printed, and never empty: PowerShell shows no balloon without a text. */
    private static String clean(String s, int most) {
        // a leading "-" would be an option of the program and not text
        String t = String.valueOf(s).replaceAll("\\p{Cntrl}+", " ").replaceFirst("^[\\s-]+", "").strip();
        if (t.codePointCount(0, t.length()) > most) t = t.substring(0, t.offsetByCodePoints(0, most)) + "\u2026";
        return t.isEmpty() ? "\u2026" : t;
    }
}

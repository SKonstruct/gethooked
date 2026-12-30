package adminpanel;

import com.sirdank.gethooked.api.Mod;
import com.sirdank.gethooked.api.ModContext;
import java.awt.event.ActionListener;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.SwingUtilities;

/**
 * The game's own panel with what works on this computer alone: the map saver and the two editors. Tools that ask the
 * server for something stay behind the game's own check of the player's rights.
 */
public final class NotAdminPanel implements Mod {
    /** GLFW key codes. */
    private static final int F3 = 292, F4 = 293;

    private JFrame panel;

    @Override public void start(ModContext game) {
        game.onPatch("key", (self, args) -> {
            int key = (int) args[1];
            if (key == F4) game.call("stats", self);
            if (key == F3) {
                Object context = game.call("context", self);
                SwingUtilities.invokeLater(() -> toggle(game, context));
            }
            return null;
        });
    }

    @Override public void stop() {
        SwingUtilities.invokeLater(this::close);
    }

    private void close() {
        if (panel != null) panel.dispose();
        panel = null;
    }

    private void toggle(ModContext game, Object context) {
        if (panel != null && panel.isDisplayable()) { close(); return; }
        try {
            panel = (JFrame) game.call("panel.new", null, context);
            JMenu edit = new JMenu("Edit");
            edit.add(item("Configs...", "configs"));
            edit.add(item("Resources...", "resources"));
            panel.getJMenuBar().add(edit);
            @SuppressWarnings("unchecked") JComboBox<Object> tools = (JComboBox<Object>) game.call("panel.tools", panel);
            tools.addItem(game.call("saver.new", null, context, panel));
            panel.setTitle("Client panel");
            panel.setVisible(true);
        } catch (Throwable t) {
            game.log("the panel did not open: " + t);
            close();
        }
    }

    /** The panel answers these two commands without a menu of its own for them. */
    private JMenuItem item(String text, String command) {
        JMenuItem i = new JMenuItem(text);
        i.setActionCommand(command);
        i.addActionListener((ActionListener) panel);
        return i;
    }
}

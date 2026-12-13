// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Vincent Vonk

package soapui.systemtheme;

import com.jgoodies.looks.plastic.PlasticXPLookAndFeel;
import java.awt.*;
import java.awt.image.BufferedImage;
import javax.swing.*;
import javax.swing.table.*;
import javax.swing.text.JTextComponent;
import javax.swing.tree.*;

public final class ThemeStateRegressionTests {
    private static int checks;
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }

    public static void main(String[] args) {
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    UIManager.setLookAndFeel(new PlasticXPLookAndFeel());
                    String test = args.length == 0 ? "all" : args[0];
                    if (test.equals("all") || test.equals("renderers")) renderers();
                    if (test.equals("all") || test.equals("colors")) colors();
                    if (test.equals("all") || test.equals("toolbars")) toolbars();
                    if (test.equals("all") || test.equals("snapshots")) snapshots();
                    if (test.equals("all") || test.equals("icons")) icons();
                    if (test.equals("all") || test.equals("proxy")) proxy();
                } catch (Exception e) { throw new RuntimeException(e); }
            });
            System.out.println("PASS: " + checks + " theme state checks");
            System.exit(0);
        } catch (Throwable failure) { failure.printStackTrace(); System.exit(1); }
    }

    private static Icon icon() {
        return new ImageIcon(new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB));
    }

    private static void icons() throws Exception {
        ThemeEngine engine = new ThemeEngine();
        for (int cycle = 0; cycle < 2; cycle++) {
            for (String change : new String[]{"none", "replace", "repatch", "remove", "onlyDisabled", "onlyNormal"}) {
                JLabel label = new JLabel();
                JButton button = new JButton();
                Icon a = icon(), disabled = icon();
                label.setIcon(a); label.setDisabledIcon(disabled);
                button.setIcon(a); button.setDisabledIcon(disabled);
                engine.setDark(true, label, button);
                Icon wrapper = button.getIcon();
                engine.patchTree(button);
                check(wrapper != a && wrapper == button.getIcon(), "stacked normal wrappers");
                Icon b = change.equals("remove") ? null : icon();
                Icon d = change.equals("remove") ? null : icon();
                if (!change.equals("none") && !change.equals("onlyDisabled")) {
                    label.setIcon(b); button.setIcon(b);
                } else b = a;
                if (!change.equals("none") && !change.equals("onlyNormal")) {
                    label.setDisabledIcon(d); button.setDisabledIcon(d);
                } else d = disabled;
                if (change.equals("repatch")) {
                    engine.patchTree(label); engine.patchTree(button);
                    check(label.getIcon() != b && button.getDisabledIcon() != d, "replacement not themed");
                }
                engine.setDark(false, label, button);
                check(label.getIcon() == b && label.getDisabledIcon() == d, "label icons: " + change);
                check(button.getIcon() == b && button.getDisabledIcon() == d, "button icons: " + change);
            }
        }
        JLabel dynamic = new JLabel(icon());
        int listeners = dynamic.getPropertyChangeListeners("icon").length;
        engine.setDark(true, dynamic);
        Icon derived = dynamic.getDisabledIcon();
        dynamic.setIcon(null);
        check(dynamic.getDisabledIcon() == null && derived != null, "label retained derived status");
        engine.patchTree(dynamic);
        engine.setDark(false, dynamic);
        check(dynamic.getIcon() == null && dynamic.getDisabledIcon() == null, "removed label status restored");
        check(dynamic.getPropertyChangeListeners("icon").length == listeners, "label listener leaked");
        for (Icon special : new Icon[]{com.eviware.soapui.support.UISupport.HELP_ICON,
                com.eviware.soapui.support.UISupport.createImageIcon("/toggle_tabs.gif")}) {
            JButton button = new JButton(special);
            engine.setDark(true, button);
            Icon next = icon();
            button.setIcon(next);
            engine.patchTree(button);
            check(button.getIcon() instanceof ContrastIcon, "old special icon reused");
            engine.setDark(false, button);
            check(button.getIcon() == next, "special replacement lost");
        }
    }

    private static void proxy() throws Exception {
        ThemeEngine engine = new ThemeEngine();
        Action action = new AbstractAction("Proxy", icon()) {
            public void actionPerformed(java.awt.event.ActionEvent event) {}
        };
        JToggleButton proxy = new JToggleButton(action);
        for (int i = 0; i < 3; i++) {
            boolean on = !proxy.isSelected();
            Icon next = icon(), previousDisabled = proxy.getDisabledIcon();
            String description = on ? "Disable proxy" : "Enable proxy";
            int listeners = proxy.getPropertyChangeListeners("icon").length;
            engine.setDark(true, proxy);
            Icon oldWrapper = proxy.getDisabledIcon();
            action.putValue(Action.SMALL_ICON, next);
            check(oldWrapper == null || proxy.getDisabledIcon() != oldWrapper, "disabled status stale in Dark");
            action.putValue(Action.SHORT_DESCRIPTION, description);
            proxy.setSelected(on);
            SwingUtilities.updateComponentTreeUI(proxy);
            if (i > 0) engine.patchTree(proxy);
            engine.setDark(false, proxy);
            check(proxy.getIcon() == next, "stale proxy icon");
            check(proxy.getPropertyChangeListeners("icon").length == listeners, "icon listener leaked");
            check(proxy.isSelected() == on && description.equals(proxy.getToolTipText()), "proxy status mismatch");
            check(previousDisabled == null || proxy.getDisabledIcon() != previousDisabled, "stale derived disabled icon");
        }
    }

    private static void snapshots() throws Exception {
        JTable table = new JTable(2, 2);
        ThemeEngine engine = new ThemeEngine();
        JPanel root = new JPanel();
        root.add(table);
        TableCellRenderer renderer = table.getDefaultRenderer(Object.class);
        check(!engine.hasSnapshot(table), "unexpected snapshot");
        engine.setDark(true, root);
        root.remove(table);
        check(engine.hasSnapshot(table), "detached snapshot lost");
        engine.patchTree(table);
        engine.setDark(false, root);
        check(!engine.hasSnapshot(table) && !engine.hasSnapshot(root), "snapshot not cleared");
        check(table.getDefaultRenderer(Object.class) == renderer, "detached renderer lost");
        engine.setDark(true, table);
        table.setDefaultRenderer(Object.class, null);
        engine.patchTree(table);
        engine.setDark(false, table);
        check(table.getDefaultRenderer(Object.class) == null, "Object removal lost");
    }

    private static void renderers() throws Exception {
        ThemeEngine engine = new ThemeEngine();
        for (boolean patch : new boolean[]{false, true, true}) {
            JTable table = new JTable(2, 2);
            TableColumn first = table.getColumnModel().getColumn(0);
            DefaultTableCellRenderer original = new DefaultTableCellRenderer();
            original.setForeground(Color.BLUE);
            first.setCellRenderer(original);
            JTree tree = new JTree();
            DefaultTreeCellRenderer initial = new DefaultTreeCellRenderer();
            tree.setCellRenderer(initial);
            Color text = initial.getTextNonSelectionColor();
            table.setRowSelectionInterval(0, 0);
            tree.setSelectionRow(1);
            engine.setDark(true, table, tree);
            table.prepareRenderer(first.getCellRenderer(), 0, 0);
            DefaultTableCellRenderer next = new DefaultTableCellRenderer(), column = new DefaultTableCellRenderer();
            DefaultTreeCellRenderer replacement = new DefaultTreeCellRenderer();
            table.setDefaultRenderer(Object.class, next);
            table.setDefaultRenderer(Number.class, null);
            first.setCellRenderer(column);
            tree.setCellRenderer(replacement);
            if (patch) {
                engine.patchTree(table); engine.patchTree(tree);
                TableCellRenderer wrapper = first.getCellRenderer();
                TreeCellRenderer treeWrapper = tree.getCellRenderer();
                engine.patchTree(table); engine.patchTree(tree);
                check(wrapper != column && first.getCellRenderer() == wrapper, "column wrapper duplicated or missing");
                check(treeWrapper != replacement && tree.getCellRenderer() == treeWrapper, "tree wrapper duplicated or missing");
                check(table.getDefaultRenderer(Number.class) == table.getDefaultRenderer(Object.class), "fallback shadowed");
                Component cell = table.prepareRenderer(wrapper, 0, 0);
                check(ThemeEngine.SELECT.equals(cell.getBackground()) && ThemeEngine.FG.equals(cell.getForeground()), "selection");
                cell.setSize(100, 24);
                Graphics g = new BufferedImage(100, 24, BufferedImage.TYPE_INT_RGB).getGraphics();
                try { cell.paint(g); } finally { g.dispose(); }
                check(column.getParent() == null, "shared renderer still parented to surface");
                table.clearSelection();
                check(!ThemeEngine.SELECT.equals(table.prepareRenderer(wrapper, 0, 0).getBackground()),
                    "selection color stuck after deselection");
                table.setRowSelectionInterval(0, 0);
                column.setForeground(Color.ORANGE);
                Component node = treeWrapper.getTreeCellRendererComponent(tree, "node", true, false, true, 1, false);
                check(ThemeEngine.FG.equals(node.getForeground()), "tree text contrast");
            }
            engine.setDark(false, table, tree);
            check(table.getDefaultRenderer(Object.class) == next, "default renderer overwritten");
            check(first.getCellRenderer() == column && tree.getCellRenderer() == replacement, "host renderer lost");
            if (patch) check(column.getForeground() == Color.ORANGE, "host renderer color lost");
            check(text.equals(initial.getTextNonSelectionColor()), "old tree colors");
            check(Color.BLUE.equals(original.getForeground()), "old table colors");
            check(table.isRowSelected(0) && tree.isRowSelected(1), "selection lost");
            table.setDefaultRenderer(Object.class, original);
            check(table.getDefaultRenderer(Number.class) == original, "fallback frozen");
            engine.setDark(true, table, tree);
            first.setCellRenderer(null);
            tree.setCellRenderer(null);
            TreeCellRenderer fallback = tree.getCellRenderer(); // BasicTreeUI may immediately supply a default.
            table.setDefaultRenderer(Boolean.class, null);
            if (patch) { engine.patchTree(table); engine.patchTree(tree); }
            engine.setDark(false, table, tree);
            check(first.getCellRenderer() == null && tree.getCellRenderer() == fallback, "removed renderer revived");
            check(table.getDefaultRenderer(Boolean.class) == original, "default removal lost");
            first.setCellRenderer(column);
            engine.setDark(true, table);
            DefaultTableColumnModel model = new DefaultTableColumnModel();
            TableColumn fresh = new TableColumn(0);
            fresh.setCellRenderer(next); model.addColumn(fresh);
            table.setColumnModel(model);
            if (patch) engine.patchTree(table);
            engine.setDark(false, table);
            check(table.getColumnModel() == model && fresh.getCellRenderer() == next, "new model changed");
            check(first.getCellRenderer() == column, "detached column still wrapped");
        }
    }

    private static JTextComponent[] editors() {
        return new JTextComponent[]{new JTextField(), new JPasswordField(), new JFormattedTextField(),
            new JTextArea(), new JTextPane(), new JEditorPane()};
    }

    private static Color[] palette(JTextComponent field) {
        return new Color[]{field.getBackground(), field.getForeground(), field.getCaretColor(),
            field.getSelectionColor(), field.getSelectedTextColor(), field.getDisabledTextColor()};
    }

    private static void colors() throws Exception {
        ThemeEngine engine = new ThemeEngine();
        JPanel root = new JPanel();
        Object previous = UIManager.get("Panel.foreground");
        engine.setDark(true, root);
        JLabel failed = new JLabel("Failed"), standard = new JLabel(), changed = new JLabel();
        Color red = new Color(192, 12, 12);
        failed.setForeground(red);
        root.add(failed); root.add(standard); root.add(changed);
        var syntax = new org.fife.ui.rsyntaxtextarea.RSyntaxTextArea();
        syntax.setMarginLineColor(red);
        root.add(syntax);
        JTextComponent[] explicit = editors(), defaults = editors();
        Object[] documents = new Object[explicit.length];
        Color[][] expected = new Color[explicit.length][];
        for (int i = 0; i < explicit.length; i++) {
            JTextComponent field = explicit[i];
            field.setText("Unsaved work");
            documents[i] = field.getDocument();
            field.setCaretPosition(2); field.moveCaretPosition(7);
            field.setForeground(red); field.setBackground(new Color(ThemeEngine.INPUT.getRGB()));
            field.setCaretColor(Color.GREEN); field.setSelectionColor(Color.ORANGE);
            field.setSelectedTextColor(Color.YELLOW); field.setDisabledTextColor(Color.PINK);
            expected[i] = palette(field);
            root.add(field); root.add(defaults[i]);
        }
        engine.patchTree(root);
        Font hostFont = new Font(Font.MONOSPACED, Font.BOLD, 18);
        syntax.setFont(hostFont);
        syntax.setMarkOccurrencesColor(Color.MAGENTA);
        changed.setForeground(red);
        UIManager.put("Panel.foreground", red);
        var border = BorderFactory.createLineBorder(Color.GRAY);
        changed.setBorder(border);
        explicit[0].setCaretColor(Color.MAGENTA);
        expected[0][2] = Color.MAGENTA;
        engine.patchTree(root);
        explicit[1].setSelectionColor(Color.BLUE);
        expected[1][3] = Color.BLUE;
        engine.setDark(false, root);
        check(UIManager.get("Panel.foreground") == red, "host UIManager override lost");
        UIManager.put("Panel.foreground", previous);
        check(syntax.getFont().equals(hostFont), "host font change lost");
        check(syntax.getMarginLineColor() == red && Color.MAGENTA.equals(syntax.getMarkOccurrencesColor()),
            "syntax editor custom colors lost");
        check(changed.getBorder() == border, "late host border lost");
        check(failed.getForeground() == red, "late failure color lost");
        check(changed.getForeground() == red, "updated foreground lost");
        JLabel fresh = new JLabel();
        check(fresh.getBackground().equals(standard.getBackground()) && fresh.getForeground().equals(standard.getForeground()),
            "default label colors");
        JTextComponent[] light = editors();
        for (int i = 0; i < explicit.length; i++) {
            JTextComponent field = explicit[i];
            check(java.util.Arrays.equals(expected[i], palette(field)), "explicit colors " + i);
            check(java.util.Arrays.equals(palette(light[i]), palette(defaults[i])), "default colors " + i);
            check(documents[i] == field.getDocument() && "Unsaved work".equals(field.getText()), "unsaved text " + i);
            check(field.getCaret().getDot() == 7 && field.getCaret().getMark() == 2, "selection lost " + i);
        }
    }

    private static void toolbars() {
        ToolbarPaintGuard guard = new ToolbarPaintGuard();
        JPanel a = new JPanel(new BorderLayout()), b = new JPanel();
        JToolBar bar = new JToolBar();
        int[] clicks = {0};
        JButton button = bar.add(new AbstractAction("Test") {
            public void actionPerformed(java.awt.event.ActionEvent event) { clicks[0]++; }
        });
        for (boolean patch : new boolean[]{false, true}) {
            a.add(bar, BorderLayout.NORTH);
            guard.install(bar);
            b.add(bar);
            if (patch) guard.install(bar);
            guard.restore(); guard.restore();
            check(bar.getParent() == b && b.getComponentCount() == 1, "moved toolbar stolen");
            check(a.getComponentCount() == 0, "orphan layer");
        }
        a.add(bar, BorderLayout.NORTH);
        a.add(new JLabel(), BorderLayout.CENTER);
        guard.install(bar); guard.restore();
        check(a.getComponentZOrder(bar) == 0 && BorderLayout.NORTH.equals(((BorderLayout)a.getLayout()).getConstraints(bar)),
            "order or layout changed");
        button.doClick();
        check(clicks[0] == 1 && button.getParent() == bar, "toolbar action");
        guard.install(bar);
        bar.getParent().remove(bar);
        guard.restore();
        check(bar.getParent() == null && a.getComponentCount() == 1, "removed toolbar resurrected");
        a.add(bar, BorderLayout.NORTH);
        guard.install(bar);
        @SuppressWarnings("unchecked") JLayer<JComponent> layer = (JLayer<JComponent>)bar.getParent();
        JLabel replacement = new JLabel("Host");
        layer.setView(replacement);
        guard.restore();
        check(layer.getView() == replacement && layer.getParent() == a && bar.getParent() == null, "host layer content lost");
    }
}

// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Vincent Vonk

package soapui.systemtheme;

import com.jgoodies.looks.plastic.PlasticLookAndFeel;
import com.jgoodies.looks.plastic.PlasticTheme;
import com.jgoodies.looks.plastic.PlasticXPLookAndFeel;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.Window;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.MatteBorder;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.metal.MetalLookAndFeel;
import javax.swing.plaf.metal.MetalTheme;
import soapui.systemtheme.RendererTheme.TableSnapshot;
import soapui.systemtheme.RendererTheme.TreeSnapshot;
import javax.swing.text.JTextComponent;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.Style;
import org.fife.ui.rsyntaxtextarea.SyntaxScheme;
import org.fife.ui.rsyntaxtextarea.TokenTypes;

/** All operations run on Swing's EDT. No documents or SoapUI project models are changed. */
final class ThemeEngine {
    static final Color BG = new Color(0x25282e), INPUT = new Color(0x1d2025);
    static final Color FG = new Color(0xe3e6eb), MUTED = new Color(0xa3acb9);
    static final Color LINE = new Color(0x495361), SELECT = new Color(0x345a85);
    // A snapshot can refer back to its owner via columns, listeners or renderers.
    // Keep it on the Swing component itself. Only plain AWT color snapshots live in the index.
    private final Object snapshotKey = new Object();
    private final Map<Component, Snapshot> originals = new WeakHashMap<>();
    private final RendererTheme renderers = new RendererTheme();
    private final MenuBarTheme menuBars = new MenuBarTheme();
    private final Map<Object, Object> defaultValues = new LinkedHashMap<>();
    private final Map<Object, Object> installedDefaults = new LinkedHashMap<>();
    private final Map<String,Object> titleIconDefaults = new LinkedHashMap<>();
    private final ToolbarPaintGuard toolbarPaint = new ToolbarPaintGuard();
    private final AboutPaneTheme aboutPanes = new AboutPaneTheme();
    private FxWebTheme webTheme;
    private LookAndFeel originalLaf;
    private PlasticTheme originalPlastic;
    private MetalTheme originalMetal;
    private boolean dark;
    private boolean applying;
    private boolean restoring;

    boolean isDark() { return dark && !restoring; }
    boolean isApplying() { return applying; }
    boolean needsRestore() { return restoring; }

    void close() {
        edt();
        if (!dark && !restoring) return;
        applying = true;
        try { restoreLight(Window.getWindows()); }
        finally { applying = false; }
    }

    private static void edt() {
        if (!SwingUtilities.isEventDispatchThread()) throw new IllegalStateException("Theme changes require the EDT");
    }

    void setDark(boolean value, Component... roots) throws UnsupportedLookAndFeelException {
        edt();
        if (dark == value && !restoring) return;
        applying = true;
        try {
            if (value) {
                if (restoring) restoreLight(roots);
                originalLaf = UIManager.getLookAndFeel();
                originalPlastic = PlasticLookAndFeel.getPlasticTheme();
                originalMetal = MetalLookAndFeel.getCurrentTheme();
                dark = true; // Allow rollback even if capture fails partway through.
                // Snapshot before updateUI can replace original explicit colours.
                for (Component root : roots) captureTree(root);
                for (Object key : UIManager.getDefaults().keySet().toArray()) {
                    Object entry = UIManager.get(key);
                    if (entry instanceof Color) defaultValues.put(key, entry);
                }
                for (String key : new String[]{"InternalFrame.closeIcon", "InternalFrame.maximizeIcon",
                    "InternalFrame.minimizeIcon", "InternalFrame.iconifyIcon"}) titleIconDefaults.put(key,UIManager.get(key));
                // Keep delegates behind wrappers during updateUI, which can reset their colors.
                for (Component c : new ArrayList<>(originals.keySet())) protectRenderers(c);
                PlasticLookAndFeel.setPlasticTheme(new DarkPlasticTheme());
                UIManager.setLookAndFeel(new PlasticXPLookAndFeel());
                installDefaults();
                for (Component root : roots) {
                    if (root == null) continue;
                    updateTree(root);
                    patchTree(root);
                }
            } else {
                restoreLight(roots);
            }
        } finally { applying = false; }
    }

    private void protectRenderers(Component c) {
        if (c instanceof JTree tree) snapshot(c).tree.install(tree, renderers);
        if (c instanceof JTable table) snapshot(c).table.install(table, renderers);
    }

    private record Selection(JTextComponent field, javax.swing.text.Document document, int dot, int mark) {
        void restore() {
            if (field.getCaret() == null || field.getDocument() != document || Math.max(dot, mark) > document.getLength()) return;
            if (field.getCaret().getDot() != dot || field.getCaret().getMark() != mark) {
                field.setCaretPosition(mark);
                field.moveCaretPosition(dot);
            }
        }
    }

    private static void collectSelections(Component c, ArrayList<Selection> selections) {
        if (c instanceof JTextComponent t && t.getCaret() != null)
            selections.add(new Selection(t, t.getDocument(), t.getCaret().getDot(), t.getCaret().getMark()));
        if (c instanceof Container parent)
            for (Component child : parent.getComponents()) collectSelections(child, selections);
    }

    private static void updateTree(Component root) {
        // Swing may replace the caret in updateUI. Capture the user's current selection on each switch.
        var selections = new ArrayList<Selection>();
        collectSelections(root, selections);
        try { SwingUtilities.updateComponentTreeUI(root); }
        finally { selections.forEach(Selection::restore); }
    }

    private void installDefaults() {
        // SoapUI places colours in UIManager's developer overrides. Merely changing L&F leaves them white.
        defaultValues.forEach((key, old) -> {
            String name = key.toString().toLowerCase(java.util.Locale.ROOT);
            Color color = (Color) old;
            Color replacement;
            if (name.contains("selectionbackground") || name.contains("selectedbackground")) replacement = SELECT;
            else if (name.contains("selectionforeground") || name.contains("selectedforeground")) replacement = FG;
            else if (name.contains("disabled") || name.contains("inactiveforeground")) replacement = MUTED;
            else if (name.contains("foreground") || name.endsWith("text") || name.contains("textcolor")) replacement = readable(color);
            else if (name.contains("background") || name.endsWith("control") || name.endsWith("window"))
                replacement = name.contains("text") || name.startsWith("table.") || name.startsWith("tree.") ? INPUT : BG;
            else replacement = neutral(color) ? LINE : readable(color);
            installDefault(key, new ColorUIResource(replacement));
        });
        String[] text = {"TextArea", "TextField", "FormattedTextField", "PasswordField", "EditorPane", "TextPane", "Table", "Tree", "List"};
        for (String prefix : text) {
            put(prefix + ".background", INPUT); put(prefix + ".foreground", FG);
            put(prefix + ".selectionBackground", SELECT); put(prefix + ".selectionForeground", FG);
            put(prefix + ".caretForeground", FG);
        }
        put("TabbedPane.selected", BG); put("TabbedPane.unselectedBackground", INPUT);
        put("TabbedPane.foreground", FG); put("Table.gridColor", LINE);
        put("ToolTip.background", BG); put("ToolTip.foreground", FG);
        put("Menu.selectionBackground", SELECT); put("Menu.selectionForeground", FG);
        put("MenuItem.selectionBackground", SELECT); put("MenuItem.selectionForeground", FG);
        installDefault("InternalFrame.closeIcon",new TitleControlIcon(TitleControlIcon.Kind.CLOSE));
        installDefault("InternalFrame.maximizeIcon",new TitleControlIcon(TitleControlIcon.Kind.MAXIMIZE));
        installDefault("InternalFrame.minimizeIcon",new TitleControlIcon(TitleControlIcon.Kind.RESTORE));
        installDefault("InternalFrame.iconifyIcon",new TitleControlIcon(TitleControlIcon.Kind.MINIMIZE));
    }

    private void installDefault(Object key, Object value) {
        installedDefaults.put(key, value);
        UIManager.put(key, value);
    }

    private void restoreDefault(Object key, Object value) {
        if (installedDefaults.containsKey(key) && UIManager.get(key) == installedDefaults.get(key))
            UIManager.put(key, value);
    }

    private void put(String key, Color color) {
        // Existing colour defaults were captured before installing the dark L&F.
        if (!defaultValues.containsKey(key)) defaultValues.put(key, null);
        installDefault(key, new ColorUIResource(color));
    }

    private Snapshot snapshot(Component c) {
        return c instanceof JComponent jc ? (Snapshot)jc.getClientProperty(snapshotKey) : originals.get(c);
    }

    boolean hasSnapshot(Component c) {
        return snapshot(c) != null;
    }

    private Snapshot register(Component c, boolean late) {
        Snapshot state = snapshot(c);
        if (state != null) return state;
        state = new Snapshot(c, late);
        if (c instanceof JComponent jc) {
            originals.put(c, null);
            jc.putClientProperty(snapshotKey, state);
        } else originals.put(c, state);
        return state;
    }

    private void captureTree(Component c) {
        if (c == null || c instanceof CellRendererPane) return;
        register(c, false);
        if (c instanceof JMenu) captureTree(((JMenu) c).getPopupMenu());
        if (c instanceof Container) for (Component child : ((Container) c).getComponents()) captureTree(child);
    }

    void patchTree(Component c) {
        edt();
        if (!isDark() || c == null || c instanceof CellRendererPane) return;
        if (c instanceof JFrame) menuBars.install((JFrame) c);
        Snapshot snapshot = register(c, true);
        snapshot.colors.install(c);
        // GradientPanel uses foreground as a paint colour, not as its text colour.
        // An opaque panel bypasses that gradient; child labels retain readable text.
        if (c instanceof com.eviware.soapui.support.swing.GradientPanel)
            ((JComponent)c).setOpaque(true);
        if (c instanceof JEditorPane) aboutPanes.install((JEditorPane)c);
        // SoapUI's extended error dialog uses HTML without an explicit text color.
        // Let read-only HTML honor the component foreground, without replacing or
        // editing the message document. Editable request/response HTML is excluded.
        if (c instanceof JEditorPane && !((JEditorPane)c).isEditable()
            && ((JEditorPane)c).getDocument() instanceof javax.swing.text.html.HTMLDocument)
            snapshot.honorDisplay((JEditorPane)c);
        // Keep JavaFX optional: headless/disabled-browser SoapUI sessions need no FX toolkit.
        if (c.getClass().getName().equals("javafx.embed.swing.JFXPanel")) {
            if (webTheme == null) webTheme = new FxWebTheme();
            webTheme.setDark(true); webTheme.watch(c);
        }
        if(c instanceof JScrollBar && !(((JScrollBar)c).getUI() instanceof DarkScrollBarUI))
            ((JScrollBar)c).setUI(new DarkScrollBarUI());
        if (snapshot.icons != null) snapshot.icons.install((JComponent)c);
        if (c instanceof JToolBar && c.getClass().getName().startsWith("com.eviware.soapui."))
            toolbarPaint.install((JComponent)c);
        if (c instanceof JComponent) {
            Border border = ((JComponent) c).getBorder();
            if (border != snapshot.appliedBorder && border instanceof MatteBorder && ((MatteBorder) border).getMatteColor() != null
                && neutral(((MatteBorder) border).getMatteColor())) {
                java.awt.Insets in = border.getBorderInsets(c);
                snapshot.applyBorder((JComponent)c, BorderFactory.createMatteBorder(in.top, in.left, in.bottom, in.right, LINE));
            } else if (border != snapshot.appliedBorder && border instanceof javax.swing.border.LineBorder
                && neutral(((javax.swing.border.LineBorder)border).getLineColor())) {
                javax.swing.border.LineBorder line=(javax.swing.border.LineBorder)border;
                snapshot.applyBorder((JComponent)c, new javax.swing.border.LineBorder(LINE,line.getThickness(),line.getRoundedCorners()));
            }
        }
        if (c instanceof RSyntaxTextArea && snapshot.appliedSyntax == null) {
            RSyntaxTextArea editor = (RSyntaxTextArea) c;
            snapshot.appliedSyntax = darkSyntax(snapshot.syntax);
            editor.setSyntaxScheme(snapshot.appliedSyntax);
            editor.setFont(snapshot.editorFont);
        }
        protectRenderers(c);
        if (c instanceof JMenu) patchTree(((JMenu) c).getPopupMenu());
        if (c instanceof Container) for (Component child : ((Container) c).getComponents()) patchTree(child);
        c.repaint();
    }

    /** Retain every snapshot until the complete restoration succeeds, so failures can be retried. */
    private void restoreLight(Component... roots) {
        restoring = true;
        Restoration restore = new Restoration();
        if (webTheme != null) restore.attempt(() -> webTheme.setDark(false));
        restore.attempt(aboutPanes::restore);
        restore.attempt(toolbarPaint::restore);
        restore.attempt(menuBars::restore);
        restore.attempt(() -> PlasticLookAndFeel.setPlasticTheme(originalPlastic));
        restore.attempt(() -> MetalLookAndFeel.setCurrentTheme(originalMetal));
        if (originalLaf != null) restore.attempt(() -> UIManager.setLookAndFeel(originalLaf));
        titleIconDefaults.forEach((key, value) -> restore.attempt(() -> restoreDefault(key, value)));
        defaultValues.forEach((key, value) -> restore.attempt(() -> restoreDefault(key, value)));
        var live = new ArrayList<>(originals.keySet());
        for (Component c : live) restore.attempt(() -> {
            protectRenderers(c);
            if (c instanceof RSyntaxTextArea editor) snapshot(c).beforeEditorUpdate(editor);
        });
        for (Component root : roots) if (root != null)
            restore.attempt(() -> updateTree(root));
        for (Component c : live) restore.attempt(() -> snapshot(c).restore(c));
        // Renderer caches must be restored after all component snapshots.
        for (Component c : live) if (c instanceof JTable table)
            restore.attempt(() -> snapshot(c).table.restore(table));
        restore.attempt(renderers::restore);
        for (Component root : roots) if (root != null)
            restore.attempt(() -> { root.invalidate(); root.validate(); root.repaint(); });
        restore.finish();
        for (Component c : live) if (c instanceof JComponent jc) jc.putClientProperty(snapshotKey, null);
        originals.clear(); defaultValues.clear(); titleIconDefaults.clear(); installedDefaults.clear();
        dark = false;
        restoring = false;
    }

    private static final class Restoration {
        @FunctionalInterface interface Step { void run() throws Exception; }
        private RuntimeException failure;
        void attempt(Step step) {
            try { step.run(); }
            catch (Exception e) {
                if (failure == null) failure = new IllegalStateException("Appearance restoration incomplete; retry is available", e);
                else failure.addSuppressed(e);
            }
        }
        void finish() { if (failure != null) throw failure; }
    }

    static boolean neutral(Color c) {
        if (c == null) return false;
        return Math.max(c.getRed(), Math.max(c.getGreen(), c.getBlue()))
            - Math.min(c.getRed(), Math.min(c.getGreen(), c.getBlue())) < 45;
    }

    static Color readable(Color c) {
        if (c == null || neutral(c)) return FG;
        float[] hsb = Color.RGBtoHSB(c.getRed(), c.getGreen(), c.getBlue(), null);
        return Color.getHSBColor(hsb[0], Math.min(hsb[1], .60f), Math.max(hsb[2], .88f));
    }

    private static SyntaxScheme darkSyntax(SyntaxScheme original) {
        SyntaxScheme scheme = (SyntaxScheme) original.clone();
        for (int i = 0; i < scheme.getStyleCount(); i++) {
            Style style = scheme.getStyle(i);
            if (style != null) { style.foreground = readable(style.foreground); style.background = null; }
        }
        int[] comments = {TokenTypes.COMMENT_EOL, TokenTypes.COMMENT_MULTILINE, TokenTypes.COMMENT_DOCUMENTATION};
        int[] keywords = {TokenTypes.RESERVED_WORD, TokenTypes.RESERVED_WORD_2, TokenTypes.DATA_TYPE, TokenTypes.MARKUP_TAG_NAME, TokenTypes.MARKUP_TAG_DELIMITER};
        int[] strings = {TokenTypes.LITERAL_STRING_DOUBLE_QUOTE, TokenTypes.LITERAL_CHAR, TokenTypes.MARKUP_TAG_ATTRIBUTE_VALUE};
        for (int token : comments) setToken(scheme, token, new Color(0x99ad8a));
        for (int token : keywords) setToken(scheme, token, new Color(0x8bbcff));
        for (int token : strings) setToken(scheme, token, new Color(0xe2b891));
        setToken(scheme, TokenTypes.MARKUP_TAG_ATTRIBUTE, new Color(0xc3a6ee));
        return scheme;
    }

    private static void setToken(SyntaxScheme scheme, int token, Color color) {
        Style style = scheme.getStyle(token);
        if (style != null) style.foreground = color;
    }

    private static final class Snapshot {
        final ComponentColors colors;
        Border border, appliedBorder;
        final SyntaxScheme syntax;
        SyntaxScheme appliedSyntax;
        Font editorFont;
        final boolean bornDark;
        final TableSnapshot table;
        final TreeSnapshot tree;
        final IconSnapshot icons;
        final javax.swing.plaf.ScrollBarUI scrollUI;
        final boolean opaque;
        Object honorDisplayProperties;
        boolean displayApplied;

        Snapshot(Component c, boolean bornDark) {
            colors = new ComponentColors(c, bornDark);
            opaque = c instanceof JComponent && ((JComponent)c).isOpaque();
            this.bornDark = bornDark;
            syntax = c instanceof RSyntaxTextArea editor ? (SyntaxScheme)editor.getSyntaxScheme().clone() : null;
            if (syntax != null) editorFont = c.getFont();
            scrollUI=c instanceof JScrollBar ? ((JScrollBar)c).getUI() : null;
            icons = c instanceof AbstractButton || c instanceof JLabel ? new IconSnapshot((JComponent)c) : null;
            table = c instanceof JTable ? new TableSnapshot() : null;
            tree = c instanceof JTree ? new TreeSnapshot() : null;
        }

        void beforeEditorUpdate(RSyntaxTextArea editor) {
            // RSyntaxTextArea.updateUI resets its font and may rebuild the syntax scheme.
            // Retain a host replacement made since the last patch.
            editorFont = editor.getFont();
            if (editor.getSyntaxScheme() != appliedSyntax) appliedSyntax = null;
        }

        void applyBorder(JComponent c, Border replacement) {
            border = c.getBorder();
            appliedBorder = replacement;
            c.setBorder(replacement);
        }

        void honorDisplay(JEditorPane pane) {
            Object value = pane.getClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES);
            if (value == Boolean.TRUE) return;
            honorDisplayProperties = value;
            displayApplied = true;
            pane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        }

        void restore(Component c) {
            if (c instanceof com.eviware.soapui.support.swing.GradientPanel) ((JComponent)c).setOpaque(opaque);
            if(scrollUI!=null && !bornDark)((JScrollBar)c).setUI(scrollUI);
            if (icons != null) icons.restore((JComponent)c);
            if(tree!=null)tree.restore((JTree)c);
            if (c instanceof RSyntaxTextArea editor) {
                if (appliedSyntax != null) editor.setSyntaxScheme((SyntaxScheme)syntax.clone());
                editor.setFont(editorFont);
            }
            colors.restore(c);
            if (appliedBorder != null && c instanceof JComponent jc && jc.getBorder() == appliedBorder) {
                if (border instanceof javax.swing.plaf.UIResource) jc.setBorder(UIManager.getBorder(colors.prefix() + ".border"));
                else jc.setBorder(border);
            }
            if (displayApplied && c instanceof JEditorPane pane
                    && pane.getClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES) == Boolean.TRUE)
                pane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, honorDisplayProperties);
            c.repaint();
        }
    }

    private static final class DarkPlasticTheme extends PlasticTheme {
        private ColorUIResource color(Color value) { return new ColorUIResource(value); }
        @Override public String getName() { return "SoapUI System Dark"; }
        @Override protected ColorUIResource getPrimary1() { return color(LINE); }
        @Override protected ColorUIResource getPrimary2() { return color(SELECT); }
        @Override protected ColorUIResource getPrimary3() { return color(BG); }
        @Override protected ColorUIResource getSecondary1() { return color(LINE); }
        @Override protected ColorUIResource getSecondary2() { return color(LINE); }
        @Override protected ColorUIResource getSecondary3() { return color(BG); }
        @Override protected ColorUIResource getBlack() { return color(FG); }
        @Override protected ColorUIResource getWhite() { return color(INPUT); }
        @Override public ColorUIResource getControlTextColor() { return color(FG); }
        @Override public ColorUIResource getUserTextColor() { return color(FG); }
        @Override public ColorUIResource getSystemTextColor() { return color(FG); }
        @Override public ColorUIResource getMenuForeground() { return color(FG); }
        @Override public ColorUIResource getMenuItemBackground() { return color(BG); }
        @Override public ColorUIResource getMenuItemSelectedBackground() { return color(SELECT); }
        @Override public ColorUIResource getMenuItemSelectedForeground() { return color(FG); }
    }
}

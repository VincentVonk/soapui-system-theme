// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Vincent Vonk

package soapui.systemtheme;

import java.awt.Color;
import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import javax.swing.*;
import javax.swing.plaf.UIResource;
import javax.swing.text.JTextComponent;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rtextarea.Gutter;
import static soapui.systemtheme.ThemeEngine.*;

/** One baseline and one ownership check per property, never inferred from another RGB value. */
final class ComponentColors {
    private final List<Property<?>> properties = new ArrayList<>();
    private final Property<Component> background, foreground;
    private final String prefix;
    private final boolean late;

    ComponentColors(Component c, boolean late) {
        this.late = late;
        String id = c instanceof JComponent jc ? jc.getUIClassID() : null;
        prefix = id != null && id.endsWith("UI") ? id.substring(0, id.length() - 2) : "Panel";
        background = add(c, "background", Component::getBackground, Component::setBackground, null);
        foreground = add(c, "foreground", Component::getForeground, Component::setForeground, null);
        if (c instanceof JTextComponent t) {
            add(t, "caretForeground", JTextComponent::getCaretColor, JTextComponent::setCaretColor, FG);
            add(t, "selectionBackground", JTextComponent::getSelectionColor, JTextComponent::setSelectionColor, SELECT);
            add(t, "selectionForeground", JTextComponent::getSelectedTextColor, JTextComponent::setSelectedTextColor, FG);
            add(t, "inactiveForeground", JTextComponent::getDisabledTextColor, JTextComponent::setDisabledTextColor, MUTED);
        }
        if (c instanceof RSyntaxTextArea editor) {
            add(editor, null, RSyntaxTextArea::getCurrentLineHighlightColor, RSyntaxTextArea::setCurrentLineHighlightColor, new Color(0x2c323c));
            add(editor, null, RSyntaxTextArea::getMarginLineColor, RSyntaxTextArea::setMarginLineColor, LINE);
            add(editor, null, RSyntaxTextArea::getMatchedBracketBGColor, RSyntaxTextArea::setMatchedBracketBGColor, SELECT);
            add(editor, null, RSyntaxTextArea::getMatchedBracketBorderColor, RSyntaxTextArea::setMatchedBracketBorderColor, MUTED);
            add(editor, null, RSyntaxTextArea::getMarkOccurrencesColor, RSyntaxTextArea::setMarkOccurrencesColor, SELECT);
            add(editor, null, RSyntaxTextArea::getHyperlinkForeground, RSyntaxTextArea::setHyperlinkForeground, new Color(0x8bbcff));
            add(editor, null, RSyntaxTextArea::getTabLineColor, RSyntaxTextArea::setTabLineColor, LINE);
            // RSyntaxTextArea 2.5.0 has zero-based getters and one-based setters.
            for (int i = 0; i < editor.getSecondaryLanguageCount(); i++) {
                int index = i;
                add(editor, null, e -> e.getSecondaryLanguageBackground(index),
                    (e, color) -> e.setSecondaryLanguageBackground(index + 1, color), BG);
            }
        }
        if (c instanceof Gutter g) {
            add(g, null, Gutter::getLineNumberColor, Gutter::setLineNumberColor, MUTED);
            add(g, null, Gutter::getBorderColor, Gutter::setBorderColor, LINE);
            add(g, null, Gutter::getFoldBackground, Gutter::setFoldBackground, BG);
            add(g, null, Gutter::getFoldIndicatorForeground, Gutter::setFoldIndicatorForeground, MUTED);
            add(g, null, Gutter::getActiveLineRangeColor, Gutter::setActiveLineRangeColor, SELECT);
        }
        if (c instanceof JTable table) {
            add(table, "gridColor", JTable::getGridColor, JTable::setGridColor, LINE);
            add(table, "selectionBackground", JTable::getSelectionBackground, JTable::setSelectionBackground, SELECT);
            add(table, "selectionForeground", JTable::getSelectionForeground, JTable::setSelectionForeground, FG);
        }
    }

    String prefix() { return prefix; }

    private <T extends Component> Property<T> add(T c, String key, Function<T, Color> read,
            BiConsumer<T, Color> write, Color target) {
        Property<T> property = new Property<>(c, key, read, write, target);
        properties.add(property);
        return property;
    }

    void install(Component c) {
        Color bg = c.getBackground(), fg = c.getForeground();
        boolean input = c instanceof JTextComponent || c instanceof JTable || c instanceof JTree
            || c instanceof JList || c instanceof JViewport;
        if (neutral(bg)) {
            background.target = input ? INPUT : BG;
            foreground.target = readable(fg);
        } else {
            background.target = null;
            foreground.target = neutral(fg) && bg != null && bg.getRed() + bg.getGreen() + bg.getBlue() < 390 ? FG : null;
        }
        if (c instanceof RSyntaxTextArea || c instanceof Gutter) background.target = INPUT;
        if (c instanceof RSyntaxTextArea) foreground.target = FG;
        for (Property<?> property : properties) property.install(c);
    }

    void restore(Component c) {
        for (Property<?> property : properties) property.restore(c);
    }

    // Unbound method references keep the AWT fallback free of component back-references.
    private final class Property<T extends Component> {
        final String key;
        final Function<T, Color> read;
        final BiConsumer<T, Color> write;
        Color original, applied, target;
        boolean useDefault, inspected;

        Property(T c, String key, Function<T, Color> read, BiConsumer<T, Color> write, Color target) {
            this.key = key; this.read = read; this.write = write; this.target = target;
            original = read.apply(c);
            useDefault = key != null && late && original instanceof UIResource;
        }

        @SuppressWarnings("unchecked")
        void install(Component component) {
            T c = (T) component;
            Color current = read.apply(c);
            if (inspected && current != applied) {
                original = current;
                useDefault = key != null && current instanceof UIResource;
                applied = null;
            }
            inspected = true;
            if (target == null) return;
            applied = target;
            write.accept(c, target);
        }

        @SuppressWarnings("unchecked")
        void restore(Component component) {
            T c = (T) component;
            if (applied == null || read.apply(c) != applied) return;
            Color value = useDefault ? UIManager.getColor(prefix + "." + key) : original;
            write.accept(c, useDefault && value == null ? UIManager.getColor("Panel." + key) : value);
            applied = null;
        }
    }
}

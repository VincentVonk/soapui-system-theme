// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Vincent Vonk

package soapui.systemtheme;

import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import javax.swing.*;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.TreeCellRenderer;
import static soapui.systemtheme.ThemeEngine.*;

/** One cache per dark session, including renderers shared across multiple tables. */
final class RendererTheme {
    // Values must never retain a renderer or its table.
    private final Map<Component, PaintColors> colors = new WeakHashMap<>();

    private static final class PaintColors {
        Color background, foreground, paintedBackground, paintedForeground;
        void remember(Component c) {
            if (paintedBackground == null || c.getBackground() != paintedBackground) background = c.getBackground();
            if (paintedForeground == null || c.getForeground() != paintedForeground) foreground = c.getForeground();
        }
        void restore(Component c) {
            if (paintedBackground != null && c.getBackground() == paintedBackground) c.setBackground(background);
            if (paintedForeground != null && c.getForeground() == paintedForeground) c.setForeground(foreground);
        }
    }

    void restore() {
        colors.forEach((cell, state) -> state.restore(cell));
        colors.clear();
    }

    static final class TableSnapshot {
        private final Map<Class<?>, WeakReference<TableWrapper>> types = new LinkedHashMap<>();
        // A replaced model may disappear while its table stays alive.
        private final Map<TableColumn, WeakReference<TableWrapper>> columns = new WeakHashMap<>();

        void install(JTable table, RendererTheme theme) {
            // Object first. A missing type then resolves to an existing wrapper by fallback.
            for (Class<?> type : new Class<?>[]{Object.class, Number.class, Boolean.class, java.util.Date.class, Icon.class}) {
                TableCellRenderer current = table.getDefaultRenderer(type);
                if (current == null || current instanceof TableWrapper) continue;
                TableWrapper wrapper = theme.new TableWrapper(current);
                types.put(type, new WeakReference<>(wrapper));
                table.setDefaultRenderer(type, wrapper);
            }
            for (int i = 0; i < table.getColumnCount(); i++) {
                TableColumn column = table.getColumnModel().getColumn(i);
                TableCellRenderer current = column.getCellRenderer();
                if (current == null || current instanceof TableWrapper) continue;
                TableWrapper wrapper = theme.new TableWrapper(current);
                columns.put(column, new WeakReference<>(wrapper));
                column.setCellRenderer(wrapper);
            }
        }

        void restore(JTable table) {
            types.forEach((type, reference) -> {
                TableWrapper wrapper = reference.get();
                if (wrapper != null && table.getDefaultRenderer(type) == wrapper) table.setDefaultRenderer(type, wrapper.delegate);
            });
            columns.forEach((column, reference) -> {
                TableWrapper wrapper = reference.get();
                if (wrapper != null && column.getCellRenderer() == wrapper) column.setCellRenderer(wrapper.delegate);
            });
        }
    }

    private final class TableWrapper implements TableCellRenderer {
        final TableCellRenderer delegate;
        final RendererSurface surface = new RendererSurface();
        TableWrapper(TableCellRenderer delegate) { this.delegate = delegate; }

        @Override public Component getTableCellRendererComponent(JTable table, Object value,
                boolean selected, boolean focus, int row, int column) {
            if (delegate instanceof Component c) remember(c);
            Component cell = delegate.getTableCellRendererComponent(table, value, selected, focus, row, column);
            if (cell != delegate) remember(cell);
            surface.configure(cell, selected);
            return surface;
        }
    }

    private void remember(Component c) {
        colors.computeIfAbsent(c, ignored -> new PaintColors()).remember(c);
    }

    static final class TreeSnapshot {
        private TreeWrapper wrapper;
        void install(JTree tree, RendererTheme theme) {
            TreeCellRenderer current = tree.getCellRenderer();
            if (current == null || current instanceof TreeWrapper) return;
            wrapper = theme.new TreeWrapper(current);
            tree.setCellRenderer(wrapper);
        }
        void restore(JTree tree) {
            if (wrapper != null && tree.getCellRenderer() == wrapper) tree.setCellRenderer(wrapper.delegate);
        }
    }

    private final class TreeWrapper implements TreeCellRenderer {
        final TreeCellRenderer delegate;
        final RendererSurface surface = new RendererSurface();
        TreeWrapper(TreeCellRenderer delegate) { this.delegate = delegate; }

        @Override public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected,
                boolean expanded, boolean leaf, int row, boolean focus) {
            if (delegate instanceof Component c) remember(c);
            Component cell = delegate.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, focus);
            if (cell != delegate) remember(cell);
            surface.configure(cell, selected);
            return surface;
        }
    }

    /** SoapUI's PTable.prepareRenderer may overwrite colors after the delegate returns. */
    private final class RendererSurface extends JComponent {
        private final CellRendererPane pane = new CellRendererPane();
        private Component renderer;
        private boolean selected;

        void configure(Component cell, boolean selected) {
            renderer = cell;
            this.selected = selected;
            PaintColors state = colors.get(cell);
            state.paintedBackground = cell.getBackground();
            state.paintedForeground = cell.getForeground();
            setBackground(cell.getBackground()); setForeground(cell.getForeground());
            setFont(cell.getFont()); setComponentOrientation(cell.getComponentOrientation());
        }
        @Override public void setBackground(Color color) {
            super.setBackground(selected ? SELECT : color != null && neutral(color) ? INPUT : color);
        }
        @Override public void setForeground(Color color) { super.setForeground(selected ? FG : readable(color)); }
        @Override public java.awt.Dimension getPreferredSize() {
            return renderer == null ? super.getPreferredSize() : renderer.getPreferredSize();
        }
        @Override protected void paintComponent(Graphics g) {
            if (renderer == null) return;
            Color bg = renderer.getBackground(), fg = renderer.getForeground();
            DefaultTreeCellRenderer tree = renderer instanceof DefaultTreeCellRenderer r ? r : null;
            Color plain = tree == null ? null : tree.getBackgroundNonSelectionColor();
            Color highlight = tree == null ? null : tree.getBackgroundSelectionColor();
            Icon icon = tree == null ? null : tree.getIcon();
            // Calling a DefaultTableCellRenderer setter also changes its unselected
            // color cache. Leave the delegate alone when it already paints the right colors.
            boolean changeBackground = !java.util.Objects.equals(bg, getBackground());
            boolean changeForeground = !java.util.Objects.equals(fg, getForeground());
            try {
                if (changeBackground) renderer.setBackground(getBackground());
                if (changeForeground) renderer.setForeground(getForeground());
                if (tree != null) {
                    tree.setBackgroundNonSelectionColor(INPUT); tree.setBackgroundSelectionColor(SELECT);
                    tree.setIcon(ContrastIcon.wrap(icon, !tree.isEnabled()));
                }
                pane.paintComponent(g, renderer, this, 0, 0, getWidth(), getHeight(), true);
            } finally {
                // Shared renderers must not retain this surface (and its parent table).
                pane.remove(renderer);
                if (changeBackground) renderer.setBackground(bg);
                if (changeForeground) renderer.setForeground(fg);
                if (tree != null) {
                    tree.setBackgroundNonSelectionColor(plain); tree.setBackgroundSelectionColor(highlight);
                    tree.setIcon(icon);
                }
            }
        }
        @Override public String getToolTipText(java.awt.event.MouseEvent event) {
            return renderer instanceof JComponent c ? c.getToolTipText(event) : null;
        }
    }
}

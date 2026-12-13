// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Vincent Vonk

package soapui.systemtheme;

import com.eviware.soapui.support.swing.JTableFactory;
import com.jgoodies.looks.plastic.PlasticXPLookAndFeel;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;
import javax.swing.table.*;

/** Diagnostic only. GC timing is deliberately not a release gate. */
public final class TableRetentionDiagnostic {
    private static final int SIZE = 40;
    private static final ThemeEngine engine = new ThemeEngine();
    private static final DefaultTableCellRenderer shared = new DefaultTableCellRenderer();

    private static void populate(String kind, boolean patch, List<WeakReference<JTable>> refs) {
        for (int i = 0; i < SIZE; i++) {
            JTable table = kind.equals("SoapUI")
                ? JTableFactory.getInstance().makeJTable(new DefaultTableModel(2, 2)) : new JTable(2, 2);
            if (kind.equals("owner")) table.setDefaultRenderer(Object.class, new OwnerRenderer(table));
            if (kind.equals("shared")) table.setDefaultRenderer(Object.class, shared);
            if (patch) engine.patchTree(table);
            table.prepareRenderer(table.getCellRenderer(0, 0), 0, 0);
            refs.add(new WeakReference<>(table));
        }
    }

    private static final class OwnerRenderer extends DefaultTableCellRenderer {
        final JTable owner;
        OwnerRenderer(JTable owner) { this.owner = owner; }
    }

    private static long live(List<WeakReference<JTable>> refs) {
        return refs.stream().filter(r -> !r.refersTo(null)).count();
    }

    private static void measure(String kind, String mode, List<WeakReference<JTable>> controls,
                                List<WeakReference<JTable>> patched) throws Exception {
        long until = System.nanoTime() + 2_500_000_000L;
        do {
            SwingUtilities.invokeAndWait(() -> {});
            System.gc();
            Thread.sleep(80);
        } while ((live(controls) + live(patched) > 0) && System.nanoTime() < until);
        System.out.printf("%s %s: control=%d/%d patched=%d/%d %s%n", kind, mode,
            live(controls), SIZE, live(patched), SIZE, live(controls) > 0 ? "INCONCLUSIVE" : "");
    }

    public static void main(String[] args) {
        try {
            for (String kind : List.of("JTable", "owner", "shared", "SoapUI")) {
                List<WeakReference<JTable>> controls = new ArrayList<>(), patched = new ArrayList<>();
                SwingUtilities.invokeAndWait(() -> {
                    try {
                        UIManager.setLookAndFeel(new PlasticXPLookAndFeel());
                        engine.setDark(true);
                        populate(kind, false, controls);
                        populate(kind, true, patched);
                    } catch (Exception e) { throw new RuntimeException(e); }
                });
                measure(kind, "Dark", controls, patched);
                SwingUtilities.invokeAndWait(() -> {
                    try { engine.setDark(false); }
                    catch (Exception e) { throw new RuntimeException(e); }
                });
                measure(kind, "Light", controls, patched);
            }
            System.exit(0);
        } catch (Throwable failure) { failure.printStackTrace(); System.exit(1); }
    }
}

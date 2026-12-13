// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Vincent Vonk

package soapui.systemtheme;

import com.eviware.soapui.support.UISupport;
import java.beans.PropertyChangeListener;
import javax.swing.*;
import javax.swing.plaf.UIResource;

/** Track each installed instance, including disabled icons independent of the normal icon. */
final class IconSnapshot {
    private Icon normal, disabled, normalWrapper, disabledWrapper;

    // Swing normally discards its generated disabled image on setIcon. Our wrapper
    // hides the UIResource marker, so invalidate only that cache on a host change.
    private final PropertyChangeListener invalidate = event -> {
        JComponent c = (JComponent)event.getSource();
        if (event.getNewValue() != normalWrapper && disabledWrapper != null
                && disabled(c) == disabledWrapper && (disabled == null || disabled instanceof UIResource)) {
            disabledWrapper = null;
            disabled(c, null);
        }
    };

    IconSnapshot(JComponent c) {
        normal = normal(c);
        disabled = disabled(c);
    }

    private static Icon normal(JComponent c) {
        return c instanceof JLabel label ? label.getIcon() : ((AbstractButton)c).getIcon();
    }

    private static Icon disabled(JComponent c) {
        return c instanceof JLabel label ? label.getDisabledIcon() : ((AbstractButton)c).getDisabledIcon();
    }

    private static void normal(JComponent c, Icon icon) {
        if (c instanceof JLabel label) label.setIcon(icon);
        else ((AbstractButton)c).setIcon(icon);
    }

    private static void disabled(JComponent c, Icon icon) {
        if (c instanceof JLabel label) label.setDisabledIcon(icon);
        else ((AbstractButton)c).setDisabledIcon(icon);
    }

    void install(JComponent c) {
        c.removePropertyChangeListener("icon", invalidate);
        Icon current = normal(c);
        boolean changed = normalWrapper != null && current != normalWrapper;
        Icon inactive = disabled(c);
        // updateUI can regenerate a cached L&F icon before the first patch.
        if (normalWrapper == null && current == normal && disabled instanceof UIResource
                && inactive instanceof UIResource) inactive = disabled;
        if (normalWrapper == null || changed) {
            normal = current;
            normalWrapper = null;
            if (normal != null) {
                Icon next = c instanceof AbstractButton && normal == UISupport.createImageIcon("/toggle_tabs.gif")
                    ? new TabsLayoutIcon(normal, false)
                    : c instanceof AbstractButton && normal == UISupport.HELP_ICON
                        ? new HelpGlyphIcon(normal, false) : ContrastIcon.wrap(normal, false);
                if (next != normal) {
                    normalWrapper = next;
                    normal(c, next);
                }
            }
        }
        if (disabledWrapper == null || inactive != disabledWrapper) {
            disabled = inactive;
            disabledWrapper = null;
            Icon next = normalWrapper instanceof TabsLayoutIcon && (inactive == null || inactive instanceof UIResource)
                ? new TabsLayoutIcon(normal, true) : ContrastIcon.wrap(inactive, true);
            if (next != inactive) {
                disabledWrapper = next;
                disabled(c, next);
            }
        }
        if (disabledWrapper != null && (disabled == null || disabled instanceof UIResource))
            c.addPropertyChangeListener("icon", invalidate);
    }

    void restore(JComponent c) {
        c.removePropertyChangeListener("icon", invalidate);
        boolean owned = normalWrapper != null && normal(c) == normalWrapper;
        if (owned) normal(c, normal);
        if (disabledWrapper != null && disabled(c) == disabledWrapper) {
            disabled(c, normal(c) != normal && disabled instanceof UIResource ? null : disabled);
        }
    }
}

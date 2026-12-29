/*
 * Copyright (C) 2024 European Spallation Source ERIC.
 *
 *  This program is free software; you can redistribute it and/or
 *  modify it under the terms of the GNU General Public License
 *  as published by the Free Software Foundation; either version 2
 *  of the License, or (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program; if not, write to the Free Software
 *  Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA  02111-1307, USA.
 */

package org.phoebus.saveandrestore.util;

import org.phoebus.framework.preferences.AnnotatedPreferences;
import org.phoebus.framework.preferences.Preference;

/**
 * Preferences for save-and-restore. HTTP connection preferences managed in sub-package class
 * {@link org.phoebus.saveandrestore.util.Preferences}
 */
public class Preferences {

    /**
     * Timeout for PV read operations when taking snapshot.
     */
    @Preference
    public static int connectionTimeout;

    /**
     * Timeout in ms for the response of a PV to a write operation when restoring a snapshot.
     */
    @Preference
    public static int writeTimeout;

    /**
     * Restore policy: see
     */
    @Preference
    public static RestorePolicy restorePolicy;

    static {
        AnnotatedPreferences.initialize(Preferences.class, "/save_and_restore_util_preferences.properties");
    }
}

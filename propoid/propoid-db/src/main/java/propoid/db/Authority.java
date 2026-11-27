/*
 * Copyright 2011 Sven Meier
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package propoid.db;

import propoid.core.Propoid;

/**
 * Configurable authority used for propoid content {@link android.net.Uri}s.
 *
 * <p>Historically the Java package of the propoid type was used, which makes it
 * impossible to install two apps using the same propoid classes side by side.
 * The authority can be set to the application id instead.</p>
 */
public final class Authority {

    private static String authority;

    private Authority() {
    }

    public static void set(String value) {
        authority = value;
    }

    public static String get(Class<? extends Propoid> type) {
        if (authority != null) {
            return authority;
        }

        return type.getPackage().getName();
    }
}

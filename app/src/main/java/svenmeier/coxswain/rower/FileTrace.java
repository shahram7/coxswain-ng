/*
 * Copyright 2015 Sven Meier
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
package svenmeier.coxswain.rower;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import svenmeier.coxswain.Coxswain;

public class FileTrace implements ITrace {

    public static final String TRACE_FILE = "waterrower.trace";

    private final BufferedWriter writer;

    public FileTrace(Context context) throws IOException {
        File dir = Coxswain.getExternalFilesDir(context);
        dir.mkdirs();
        dir.setReadable(true, false);

        File file = new File(dir, TRACE_FILE);
        archive(file);

        writer = new BufferedWriter(new FileWriter(file));
    }

    /**
     * Keep the previous session's trace instead of truncating it.
     */
    private void archive(File file) {
        if (!file.isFile() || file.length() == 0) {
            return;
        }

        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                .format(new Date(file.lastModified()));
        File backup = new File(file.getParentFile(), "waterrower-" + stamp + ".trace");
        for (int i = 1; backup.exists(); i++) {
            backup = new File(file.getParentFile(), "waterrower-" + stamp + "-" + i + ".trace");
        }

        file.renameTo(backup);
        // shortcut: old traces are kept indefinitely; trace is a debug feature, add retention if needed.
    }

    @Override
    public void comment(CharSequence string) {
        trace('#', string);
    }

    @Override
    public void onOutput(CharSequence string) {
        trace('>', string);
    }

    @Override
    public void onInput(CharSequence string) {
        trace('<', string);
    }

    private void trace(char prefix, CharSequence message) {
        try {
            writer.append(Long.toString(System.currentTimeMillis()));
            writer.append(prefix);
            writer.append(' ');
            writer.append(message);
            writer.append('\n');
            writer.flush();
        } catch (IOException ignore) {
        }
    }

    @Override
    public void close() {
        try {
            writer.close();
        } catch (IOException ignore) {
        }
    }
}

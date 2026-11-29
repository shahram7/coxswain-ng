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
package svenmeier.coxswain;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import androidx.annotation.LayoutRes;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewParent;

import propoid.util.content.Preference;


public class AbstractActivity extends AppCompatActivity {

    protected Preference<Boolean> darkTheme;

    protected Preference<Boolean> amoledTheme;

    private boolean darkWhenCreated;

    private boolean amoledWhenCreated;

    private BroadcastReceiver closePictureInPicture = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (android.os.Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                if (isInPictureInPictureMode()) {
                    finish();
                }
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        darkTheme = Preference.getBoolean(this, R.string.preference_theme_dark);
        amoledTheme = Preference.getBoolean(this, R.string.preference_theme_amoled);

        darkWhenCreated = darkTheme.get();
        amoledWhenCreated = amoledTheme.get();

        if (darkWhenCreated) {
            setTheme(amoledWhenCreated ? R.style.BlackTheme : R.style.DarkTheme);
        }

        super.onCreate(savedInstanceState);

        // Android 15+ enforces edge-to-edge; handle the insets ourselves.
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        setVolumeControlStream(AudioManager.STREAM_MUSIC);
    }

    @Override
    public void setContentView(@LayoutRes int layoutResID) {
        super.setContentView(layoutResID);

        Toolbar toolbar = (Toolbar) findViewById(R.id.toolbar);
        if (toolbar != null) {
            setSupportActionBar(toolbar);

            if ((this instanceof MainActivity) == false) {
                ActionBar actionBar = getSupportActionBar();
                actionBar.setDisplayHomeAsUpEnabled(true);
                actionBar.setHomeButtonEnabled(true);
            }
        }

        applyWindowInsets();
    }

    /**
     * Keep the toolbar below the status bar and the content above the
     * navigation bar. Android 15/16 enforce edge-to-edge, so without this the
     * overflow menu can end up behind the status bar.
     */
    /**
     * Fullscreen activities override this to draw below the status bar.
     */
    protected boolean applyTopInset() {
        return true;
    }

    /**
     * Fullscreen activities override this to draw below the navigation bar.
     */
    protected boolean applyBottomInset() {
        return true;
    }

    /**
     * Activities with a scrolling app bar reserve the status bar themselves and
     * override this to avoid a double inset on the toolbar.
     */
    protected boolean applyToolbarStatusBarInset() {
        return true;
    }

    private void applyWindowInsets() {
        final View root = findViewById(android.R.id.content);
        final View toolbar = findViewById(R.id.toolbar);

        if (root != null) {
            ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
                Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
                Insets cutout = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout());

                boolean fullscreen = !applyTopInset() || !applyBottomInset();

                int left = fullscreen ? cutout.left : bars.left;
                int top;
                if (fullscreen) {
                    // Keep the physical camera cutout clear, but do not reserve
                    // the status bar - it is hidden in the workout screen.
                    top = cutout.top;
                } else {
                    top = (toolbar == null) ? bars.top : 0;
                }
                int right = fullscreen ? cutout.right : bars.right;
                int bottom = fullscreen ? cutout.bottom : (applyBottomInset() ? bars.bottom : 0);

                view.setPadding(left, top, right, bottom);

                return windowInsets;
            });
        }

        if (toolbar != null) {
            int primary = ContextCompat.getColor(this, R.color.primary);
            toolbar.setBackgroundColor(primary);

            ViewParent parent = toolbar.getParent();
            if (parent instanceof View) {
                ((View) parent).setBackgroundColor(primary);
            }

            ViewCompat.setOnApplyWindowInsetsListener(toolbar, (view, windowInsets) -> {
                Insets bars = windowInsets.getInsets(
                        WindowInsetsCompat.Type.statusBars()
                                | WindowInsetsCompat.Type.displayCutout());

                int top = applyToolbarStatusBarInset() ? bars.top : 0;

                view.setPadding(view.getPaddingLeft(), top,
                        view.getPaddingRight(), view.getPaddingBottom());

                return windowInsets;
            });
        }

        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());

        // The toolbar/status bar area is blue, so use light icons there.
        controller.setAppearanceLightStatusBars(false);

        boolean dark = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        controller.setAppearanceLightNavigationBars(!dark);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case android.R.id.home:
                finish();
                return true;
            default:
                return super.onOptionsItemSelected(item);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();

        if (darkTheme.get() != darkWhenCreated || amoledTheme.get() != amoledWhenCreated) {
            recreate();
            return;
        }

        Preference.OnChangeListener recreate = new Preference.OnChangeListener() {
            @Override
            public void onChanged() {
                recreate();
            }
        };
        darkTheme.listen(recreate);
        amoledTheme.listen(recreate);

        if (android.os.Build.VERSION.SDK_INT >= Build.VERSION_CODES.N){
            String action = "close_picture_in_picture";

            LocalBroadcastManager broadcasts = LocalBroadcastManager.getInstance(this);
            broadcasts.registerReceiver(closePictureInPicture, new IntentFilter(action));
            if (!isInPictureInPictureMode()) {
                broadcasts.sendBroadcast(new Intent(action));
            }
        }
    }

    @Override
    protected void onStop() {
        darkTheme.listen(null);
        amoledTheme.listen(null);

        if (android.os.Build.VERSION.SDK_INT >= Build.VERSION_CODES.N){
            LocalBroadcastManager broadcasts = LocalBroadcastManager.getInstance(this);

            broadcasts.unregisterReceiver(closePictureInPicture);
        }

        super.onStop();
    }
}
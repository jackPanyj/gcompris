/****************************************************************************
**
** SPDX-FileCopyrightText: 2013 Digia Plc and /or its subsidiary(-ies).
** Contact: http://www.qt-project.org/legal
**
** SPDX-License-Identifier: LicenseRef-Qt-Commercial OR LGPL-3.0-only OR GPL-2.0-only or GPL-3.0-only
**
** This file is part of the QtAndroidExtras module of the Qt Toolkit.
**
****************************************************************************/

package net.gcompris;

import org.qtproject.qt.android.bindings.QtActivity;
import android.os.Bundle;
import android.media.AudioManager;
import android.content.Context;
import android.graphics.Insets;
import android.graphics.Rect;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import java.text.Collator;
import java.util.Locale;
import java.util.Arrays;
import java.util.List;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiManager.MulticastLock;
import android.app.UiModeManager;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.widget.Toast;

public class GComprisActivity extends QtActivity
{
    private static GComprisActivity m_instance;
    private List<Locale> availableLocales = null;
    private TvCursor tvCursor;
    private boolean isTv;
    /** What GCompris asked for (activity without keyboard support). */
    private boolean cursorWanted;
    /** User override with the Menu key, reset when the activity changes. */
    private Boolean cursorOverride;

    public GComprisActivity()
    {
        m_instance = this;
    }

    @Override
    public void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);
        /* Allow broadcast */
        WifiManager wifi = (WifiManager)getSystemService(Context.WIFI_SERVICE);
        if (wifi != null) {
            WifiManager.WifiLock lock = wifi.createWifiLock("gcompris");
            lock.acquire();
        }
        isTv = detectTv();
        tvCursor = new TvCursor(this, ev -> GComprisActivity.super.dispatchTouchEvent(ev));
        tvCursor.attach(this);
    }

    private boolean detectTv() {
        UiModeManager ui = (UiModeManager) getSystemService(Context.UI_MODE_SERVICE);
        if (ui != null && ui.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION)
            return true;
        PackageManager pm = getPackageManager();
        return pm.hasSystemFeature("android.software.leanback")
            || !pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN);
    }

    /**
     * Called from GCompris (QML) whenever the current page changes: true when
     * the page cannot be played with arrow keys, so the remote cursor is needed.
     */
    public static void setTvCursorWanted(final boolean wanted) {
        final GComprisActivity a = m_instance;
        if (a == null) return;
        a.runOnUiThread(() -> {
            a.cursorWanted = wanted;
            a.cursorOverride = null;
            a.applyCursor(false);
        });
    }

    private void applyCursor(boolean announce) {
        if (!isTv || tvCursor == null) return;
        boolean on = cursorOverride != null ? cursorOverride : cursorWanted;
        boolean was = tvCursor.isCursorEnabled();
        tvCursor.setCursorEnabled(on);
        if (on && !was) {
            SharedPreferences prefs = getSharedPreferences("tv", MODE_PRIVATE);
            if (announce || !prefs.getBoolean("cursorHintShown", false)) {
                prefs.edit().putBoolean("cursorHintShown", true).apply();
                Toast.makeText(this, tvText(true), Toast.LENGTH_LONG).show();
            }
        } else if (!on && was && announce) {
            Toast.makeText(this, tvText(false), Toast.LENGTH_SHORT).show();
        }
    }

    private static String tvText(boolean on) {
        boolean zh = Locale.getDefault().getLanguage().equals("zh");
        if (on)
            return zh ? "遥控光标：方向键移动，OK 点一下，长按 OK 抓起、再按 OK 放下。菜单键开关光标。"
                      : "Remote cursor: arrows move, OK clicks, hold OK to grab and press OK again to drop. Menu key toggles it.";
        return zh ? "已关闭遥控光标，方向键直接操作" : "Remote cursor off: arrow keys control the activity";
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (isTv) {
            int code = e.getKeyCode();
            if (code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_BUTTON_SELECT) {
                if (e.getAction() == KeyEvent.ACTION_UP) {
                    cursorOverride = !tvCursor.isCursorEnabled();
                    applyCursor(true);
                }
                return true;
            }
            if (tvCursor.onKey(e))
                return true;
            // Qt handles Enter/Return everywhere; the remote's OK key is DPAD_CENTER.
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_BUTTON_A) {
                KeyEvent mapped = new KeyEvent(e.getDownTime(), e.getEventTime(), e.getAction(),
                        KeyEvent.KEYCODE_ENTER, e.getRepeatCount(), e.getMetaState(),
                        e.getDeviceId(), e.getScanCode(), e.getFlags(), e.getSource());
                return super.dispatchKeyEvent(mapped);
            }
        }
        return super.dispatchKeyEvent(e);
    }

    /*
     * Force the navigation bar invisible with space used by GCompris.
     * And the status bar invisible, with space not used by GCompris if there is a camera cutout area.
     */
    private void forceFullscreen() {
        this.getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        this.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FORCE_NOT_FULLSCREEN);
        int systemUiVisibilityFlags = View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | View.INVISIBLE;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            this.getWindow().getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        }
        this.getWindow().getDecorView().setSystemUiVisibility(systemUiVisibilityFlags);
    }


    @Override
    public void onStart() {
        super.onStart();
        forceFullscreen();
    }

    @Override
    public void onResume() {
        super.onResume();
        forceFullscreen();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus)
    {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            forceFullscreen();
        }
    }

    public static boolean requestAudioFocus() {
	Context mContext = m_instance.getApplicationContext();
	AudioManager am = (AudioManager) mContext.getSystemService(Context.AUDIO_SERVICE);

	// Request audio focus for playback
	int result = am.requestAudioFocus(null,
					  // Use the music stream.
					  AudioManager.STREAM_MUSIC,
					  // Request permanent focus.
					  AudioManager.AUDIOFOCUS_GAIN);
   
	if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
	    return true;
	}
	return false;
    }

    public static void abandonAudioFocus() {
	// Abandon audio focus
	Context mContext = m_instance.getApplicationContext();
	AudioManager am = (AudioManager) mContext.getSystemService(Context.AUDIO_SERVICE);
	am.abandonAudioFocus(null);
    }

	/**
	 * Toggle activation of screen-saver
	 *
	 * Note that the window flags *must* be modified from the UI thread
	 * otherwise it has no effect.
	 *
	 * @param value  Whether screensaver should be enabled or disabled
	 */
	public void setKeepScreenOn(boolean value) {
		if (value)
			GComprisActivity.this.runOnUiThread(new Runnable() {
				public void run() {
					getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
				}
			});
		else
			GComprisActivity.this.runOnUiThread(new Runnable() {
				public void run() {
					getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
				}
			});
	}

	public int localeCompare(String a, String b, String locale)
	{
		// Only initialize once the available locales list
		if(availableLocales == null)
			availableLocales = Arrays.asList(Collator.getAvailableLocales());
		String[] parts = locale.split("[\\._]");
		Locale l;
		if (parts.length >= 2 && availableLocales.contains(new Locale(parts[0], parts[1])))
			l = new Locale(parts[0], parts[1]);
		else if (availableLocales.contains(new Locale(parts[0])))
			l = new Locale(parts[0]);
		else
			l = Locale.getDefault();
		Collator collator = Collator.getInstance(l);
		// Note: This works only if the device supports the
		// passed locale. If it does not or if an invalid locale string has been
		// passed, the collator seems to sort according to Locale.getDefault()
                return collator.compare(a, b);
	}
}

package com.example.iphonecontacts.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.media.AudioManager;

import org.junit.Test;

/**
 * Unit tests for independent "Flash on Call" and "Flash in Silent Mode Only" evaluation.
 */
public class FlashAlertPreferenceTest {

    @Test
    public void bothDisabled_neverFlashes() {
        assertFalse(ButtonStyleHelper.shouldFlashForRingerMode(
                false, false, AudioManager.RINGER_MODE_NORMAL));
        assertFalse(ButtonStyleHelper.shouldFlashForRingerMode(
                false, false, AudioManager.RINGER_MODE_VIBRATE));
        assertFalse(ButtonStyleHelper.shouldFlashForRingerMode(
                false, false, AudioManager.RINGER_MODE_SILENT));
    }

    @Test
    public void flashOnCallOnlyEnabled_flashesOnlyWhenNotSilent() {
        assertTrue(ButtonStyleHelper.shouldFlashForRingerMode(
                true, false, AudioManager.RINGER_MODE_NORMAL));
        assertFalse(ButtonStyleHelper.shouldFlashForRingerMode(
                true, false, AudioManager.RINGER_MODE_VIBRATE));
        assertFalse(ButtonStyleHelper.shouldFlashForRingerMode(
                true, false, AudioManager.RINGER_MODE_SILENT));
    }

    @Test
    public void silentOnlyEnabledIndependently_flashesOnlyInSilentOrVibrate() {
        assertFalse(ButtonStyleHelper.shouldFlashForRingerMode(
                false, true, AudioManager.RINGER_MODE_NORMAL));
        assertTrue(ButtonStyleHelper.shouldFlashForRingerMode(
                false, true, AudioManager.RINGER_MODE_VIBRATE));
        assertTrue(ButtonStyleHelper.shouldFlashForRingerMode(
                false, true, AudioManager.RINGER_MODE_SILENT));
    }

    @Test
    public void bothEnabled_flashesInAllModes() {
        assertTrue(ButtonStyleHelper.shouldFlashForRingerMode(
                true, true, AudioManager.RINGER_MODE_NORMAL));
        assertTrue(ButtonStyleHelper.shouldFlashForRingerMode(
                true, true, AudioManager.RINGER_MODE_VIBRATE));
        assertTrue(ButtonStyleHelper.shouldFlashForRingerMode(
                true, true, AudioManager.RINGER_MODE_SILENT));
    }
}

package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class NavigationBackTest {

    @Test
    public void settingsSubpagesBackLikeTopLeftButton() {
        assertEquals(0, SettingsPage.backTarget(0));
        assertEquals(0, SettingsPage.backTarget(1));
        assertEquals(0, SettingsPage.backTarget(2));
        assertEquals(6, SettingsPage.backTarget(3));
        assertEquals(6, SettingsPage.backTarget(4));
        assertEquals(4, SettingsPage.backTarget(5));
        assertEquals(0, SettingsPage.backTarget(6));
        assertEquals(0, SettingsPage.backTarget(7));
        assertEquals(0, SettingsPage.backTarget(8));
        assertEquals(0, SettingsPage.backTarget(99));
    }
}

package com.zomdroid.patch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;

public class MainScreenStatePatchApplierTest {
    /** Shaped like the 42.23 class: the video is all renderBackground() calls. */
    public static class Menu {
        public final StringBuilder drawn = new StringBuilder();

        public void renderBackground() {
            renderVideo();
        }

        private void renderVideo() {
            if (drawn.length() == 0) drawn.append("video");
        }

        private void renderOriginalBackground(float alpha) {
            drawn.append("picture ").append(alpha);
        }
    }

    public static class MenuWithoutPicture {
        public final StringBuilder drawn = new StringBuilder();

        public void renderBackground() {
            renderVideo();
        }

        private void renderVideo() {
            drawn.append("video");
        }
    }

    private static byte[] read(Class<?> type) throws Exception {
        try (InputStream in = type.getResourceAsStream("/" + type.getName().replace('.', '/') + ".class")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return out.toByteArray();
        }
    }

    private static String draw(byte[] classFile) throws Exception {
        Class<?> type = new ClassLoader(MainScreenStatePatchApplierTest.class.getClassLoader()) {
            Class<?> define() {
                return defineClass(null, classFile, 0, classFile.length);
            }
        }.define();
        Object menu = type.getDeclaredConstructor().newInstance();
        Method render = type.getMethod("renderBackground");
        render.invoke(menu);
        return type.getField("drawn").get(menu).toString();
    }

    @Test
    public void theOldPictureIsDrawnInPlaceOfTheVideo() throws Exception {
        byte[] original = read(Menu.class);
        assertEquals("video", draw(original));
        byte[] patched = MainScreenStatePatchApplier.drawOldBackground(original);
        assertEquals("picture 1.0", draw(patched));
        assertSame(patched, MainScreenStatePatchApplier.drawOldBackground(patched));
    }

    @Test
    public void withoutThePictureTheVideoIsOnlyRemoved() throws Exception {
        assertEquals("", draw(MainScreenStatePatchApplier.drawOldBackground(read(MenuWithoutPicture.class))));
    }
}

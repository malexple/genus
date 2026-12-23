package ru.mcs.genus.files;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class ThumbnailServiceTest {

    static byte[] png(int w, int h) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                img.setRGB(x, y, (x * 7 + y * 13) & 0xFFFFFF);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    @Test
    void scalesLargeImagesDown() throws Exception {
        byte[] thumb = new ThumbnailService().create(new ByteArrayInputStream(png(800, 400)));
        assertNotNull(thumb);
        BufferedImage t = ImageIO.read(new ByteArrayInputStream(thumb));
        assertEquals(320, t.getWidth());
        assertEquals(160, t.getHeight());
    }

    @Test
    void keepsSmallImagesAtTheirSize() throws Exception {
        byte[] thumb = new ThumbnailService().create(new ByteArrayInputStream(png(100, 50)));
        BufferedImage t = ImageIO.read(new ByteArrayInputStream(thumb));
        assertEquals(100, t.getWidth());
    }

    @Test
    void returnsNullForNonImages() {
        assertNull(new ThumbnailService().create(new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8))));
    }
}

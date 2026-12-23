package com.example.own.global.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** 공개 주소에 올리기 전에 촬영 위치(GPS)를 지운다. 픽셀과 회전 정보는 그대로 둔다. */
class ImageMetadataCleanerTest {

    /** GPS 위도 값 35/1, 7/1, 4321/100 (북위 35도 7분 43.21초). 결과에 이 바이트가 남으면 안 된다. */
    static final int[] LATITUDE = {35, 1, 7, 1, 4321, 100};
    static final int ORIENTATION_RIGHT_TOP = 6;

    @Test
    void jpg의_EXIF에서_GPS는_지우고_회전_정보와_픽셀은_남긴다() throws Exception {
        for (ByteOrder order : new ByteOrder[] {ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN}) {
            byte[] original = realJpeg();
            byte[] withExif = insertAfterSoi(original, app1(exifWithGps(order)));

            byte[] cleaned = clean(withExif, ImageType.JPEG);

            assertThat(indexOf(cleaned, latitudeBytes(order))).as(order + " GPS 값").isEqualTo(-1);
            assertThat(indexOf(cleaned, "N\0".getBytes(StandardCharsets.ISO_8859_1))).as(order + " 위도 방향").isEqualTo(-1);
            assertThat(orientationOf(cleaned, order)).as(order + " 회전").isEqualTo(ORIENTATION_RIGHT_TOP);
            assertThat(gpsEntryCountOf(cleaned, order)).as(order + " GPS 항목 수").isZero();
            assertThat(cleaned).hasSize(withExif.length); // 0으로 덮기만 하고 위치는 그대로
            assertThat(ImageIO.read(new ByteArrayInputStream(cleaned)).getWidth()).isEqualTo(16);
            assertThat(tail(cleaned, original.length - 2)).isEqualTo(tail(original, original.length - 2));
        }
    }

    @Test
    void jpg의_XMP와_MPF와_끝_뒤에_붙은_데이터는_뺀다() throws Exception {
        byte[] original = realJpeg();
        byte[] xmp = segment(0xE1, concat("http://ns.adobe.com/xap/1.0/\0".getBytes(StandardCharsets.ISO_8859_1),
                "<exif:GPSLatitude>35,7.72N</exif:GPSLatitude>".getBytes(StandardCharsets.UTF_8)));
        byte[] mpf = segment(0xE2, "MPF\0rest".getBytes(StandardCharsets.ISO_8859_1));
        byte[] appended = realJpeg(); // 여러 장 묶음 사진처럼 끝 뒤에 붙은 두 번째 사진
        byte[] input = concat(insertAfterSoi(original, concat(xmp, mpf)), appended);

        byte[] cleaned = clean(input, ImageType.JPEG);

        assertThat(cleaned).isEqualTo(original);
    }

    @Test
    void jpg의_IPTC에_적힌_장소_이름은_뺀다() throws Exception {
        byte[] original = realJpeg();
        // 8BIM 0x0404(IPTC) 안의 2:92 Sub-location
        byte[] place = "Gwangju OO Apt".getBytes(StandardCharsets.UTF_8);
        byte[] iptc = concat(new byte[] {0x1C, 0x02, 0x5C, 0, (byte) place.length}, place);
        byte[] photoshop = segment(0xED, concat("Photoshop 3.0\0".getBytes(StandardCharsets.ISO_8859_1),
                new byte[] {'8', 'B', 'I', 'M', 0x04, 0x04, 0, 0, 0, 0, 0, (byte) iptc.length}, iptc));

        byte[] cleaned = clean(insertAfterSoi(original, photoshop), ImageType.JPEG);

        assertThat(cleaned).isEqualTo(original);
    }

    @Test
    void 구간_사이에_다른_값이_끼어_있는_jpg도_받고_낀_값은_버린다() throws Exception {
        byte[] original = realJpeg();
        byte[] exif = app1(exifWithGps(ByteOrder.LITTLE_ENDIAN));
        byte[] zeros = new byte[5];
        // 구간 길이를 실제보다 짧게 적으면 끝부분이 구간 밖에 남는다. 그 안에 위치 글자가 있을 수 있다.
        byte[] leftover = concat(new byte[] {(byte) 0xFF, 0x00}, "35.1595N".getBytes(StandardCharsets.ISO_8859_1));

        byte[] cleaned = clean(insertAfterSoi(original, concat(exif, zeros, leftover, new byte[] {(byte) 0xFF})),
                ImageType.JPEG);

        assertThat(cleaned).isEqualTo(clean(insertAfterSoi(original, exif), ImageType.JPEG));
        assertThat(ImageIO.read(new ByteArrayInputStream(cleaned)).getWidth()).isEqualTo(16);
    }

    @Test
    void 낀_값에_썸네일_시작이나_예약된_마커가_있으면_깨진_사진이다() throws Exception {
        byte[] original = realJpeg();
        byte[] xmp = segment(0xE1, "http://ns.adobe.com/xap/1.0/\0 GPSLatitude".getBytes(StandardCharsets.ISO_8859_1));
        for (int marker : new int[] {0xD8, 0x02, 0xBF, 0xC8, 0xDE, 0xF0}) {
            // 길이처럼 읽히는 값(00 40)이 뒤에 있어도 구간으로 보고 복사하면 안 된다
            byte[] fake = {0x00, (byte) 0xFF, (byte) marker, 0x00, 0x40};
            byte[] input = insertAfterSoi(original, concat(fake, xmp));

            assertThatThrownBy(() -> ImageMetadataCleaner.removeLocation(input, ImageType.JPEG))
                    .as("FF %02X", marker)
                    .isInstanceOf(ImageMetadataCleaner.MalformedImageException.class);
        }
    }

    @Test
    void 카메라_전용_구간은_빼고_색_프로필과_Adobe_정보는_남긴다() throws Exception {
        byte[] original = realJpeg();
        byte[] icc = segment(0xE2, "ICC_PROFILE\0\1\1profile".getBytes(StandardCharsets.ISO_8859_1));
        byte[] adobe = segment(0xEE, "Adobe\0d\0\0\0\0\1".getBytes(StandardCharsets.ISO_8859_1));
        byte[] actionCam = segment(0xE6, "GoPro\0GPS5 35.1595".getBytes(StandardCharsets.ISO_8859_1));
        byte[] unknownApp1 = segment(0xE1, "maker GPS 35.1595".getBytes(StandardCharsets.ISO_8859_1));

        byte[] cleaned = clean(insertAfterSoi(original, concat(icc, actionCam, unknownApp1, adobe)), ImageType.JPEG);

        assertThat(cleaned).isEqualTo(insertAfterSoi(original, concat(icc, adobe)));
    }

    @Test
    void 머리글_끝이_0이_아닌_EXIF도_GPS를_지우고_회전_정보는_남긴다() throws Exception {
        ByteOrder order = ByteOrder.LITTLE_ENDIAN;
        byte[] exif = exifWithGps(order);
        byte[] variant = exif.clone();
        variant[5] = 0x01;

        byte[] cleaned = clean(insertAfterSoi(realJpeg(), app1(variant)), ImageType.JPEG);

        byte[] expected = clean(insertAfterSoi(realJpeg(), app1(exif)), ImageType.JPEG);
        expected[2 + 4 + 5] = 0x01;
        assertThat(cleaned).isEqualTo(expected);
        assertThat(indexOf(cleaned, latitudeBytes(order))).isEqualTo(-1);
    }

    @Test
    void 끝_표시가_없는_jpg도_받는다() throws Exception {
        byte[] original = realJpeg();
        byte[] withoutEoi = Arrays.copyOf(original, original.length - 2);

        assertThat(clean(withoutEoi, ImageType.JPEG)).isEqualTo(withoutEoi);
    }

    @Test
    void 시그니처만_jpg이고_그림이_없으면_깨진_사진이다() {
        byte[] garbage = concat(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF},
                "not a picture".getBytes(StandardCharsets.ISO_8859_1));
        byte[] garbageWithEoi = concat(new byte[] {(byte) 0xFF, (byte) 0xD8, 'x', 'y', (byte) 0xFF, (byte) 0xD9});

        for (byte[] broken : new byte[][] {garbage, garbageWithEoi}) {
            assertThatThrownBy(() -> ImageMetadataCleaner.removeLocation(broken, ImageType.JPEG))
                    .isInstanceOf(ImageMetadataCleaner.MalformedImageException.class);
        }
    }

    @Test
    void GPS를_고칠_수_없게_깨진_EXIF는_통째로_뺀다() throws Exception {
        byte[] original = realJpeg();
        byte[] exif = exifWithGps(ByteOrder.LITTLE_ENDIAN);
        // GPS IFD 위치를 TIFF 밖으로 바꾼다
        ByteBuffer.wrap(exif).order(ByteOrder.LITTLE_ENDIAN).putInt(GPS_POINTER_VALUE_AT, 60_000);

        byte[] cleaned = clean(insertAfterSoi(original, app1(exif)), ImageType.JPEG);

        assertThat(cleaned).isEqualTo(original);
    }

    @Test
    void 메타데이터가_없는_jpg는_그대로다() throws Exception {
        byte[] original = realJpeg();

        assertThat(clean(original, ImageType.JPEG)).isEqualTo(original);
        assertThat(clean(TestImages.jpeg(1000), ImageType.JPEG)).isEqualTo(TestImages.jpeg(1000));
    }

    @Test
    void 압축_데이터_안의_FF00과_RST는_마커로_보지_않는다() throws Exception {
        byte[] scan = {0x11, (byte) 0xFF, 0x00, 0x22, (byte) 0xFF, (byte) 0xD3, 0x33};
        byte[] input = concat(new byte[] {(byte) 0xFF, (byte) 0xD8},
                segment(0xDA, new byte[] {1, 1, 0, 0, 0x3F, 0}), scan, new byte[] {(byte) 0xFF, (byte) 0xD9});

        assertThat(clean(input, ImageType.JPEG)).isEqualTo(input);
    }

    @Test
    void 구간_길이가_파일_밖을_가리키는_jpg는_깨진_사진이다() {
        byte[] broken = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x20, 0x20, 0x20};

        assertThatThrownBy(() -> ImageMetadataCleaner.removeLocation(broken, ImageType.JPEG))
                .isInstanceOf(ImageMetadataCleaner.MalformedImageException.class);
    }

    @Test
    void png의_eXIf와_글자_조각과_IEND_뒤_데이터는_빼고_나머지는_남긴다() throws Exception {
        byte[] original = realPng();
        int afterIhdr = 8 + 25;
        byte[] input = concat(Arrays.copyOfRange(original, 0, afterIhdr),
                TestImages.pngChunk("eXIf", exifWithGps(ByteOrder.BIG_ENDIAN)),
                TestImages.pngChunk("tEXt", "Location\0Gwangju".getBytes(StandardCharsets.ISO_8859_1)),
                TestImages.pngChunk("iTXt", "XML:com.adobe.xmp\0\0\0\0\0<x/>".getBytes(StandardCharsets.ISO_8859_1)),
                Arrays.copyOfRange(original, afterIhdr, original.length),
                "trailing".getBytes(StandardCharsets.ISO_8859_1));

        byte[] cleaned = clean(input, ImageType.PNG);

        assertThat(cleaned).isEqualTo(original);
        assertThat(ImageIO.read(new ByteArrayInputStream(cleaned)).getWidth()).isEqualTo(16);
    }

    @Test
    void 조각이_잘렸거나_IEND가_없는_png는_깨진_사진이다() {
        byte[] png = TestImages.png(100);

        assertThatThrownBy(() -> ImageMetadataCleaner.removeLocation(Arrays.copyOf(png, 90), ImageType.PNG))
                .isInstanceOf(ImageMetadataCleaner.MalformedImageException.class);
        assertThatThrownBy(() -> ImageMetadataCleaner.removeLocation(Arrays.copyOf(png, png.length - 12), ImageType.PNG))
                .isInstanceOf(ImageMetadataCleaner.MalformedImageException.class);
    }

    // ---------- 테스트용 EXIF ----------

    /** exifWithGps 안에서 IFD0의 GPS 포인터 값이 있는 위치 (Exif\0\0 포함) */
    static final int GPS_POINTER_VALUE_AT = 6 + 8 + 2 + 12 + 8;

    /**
     * Exif\0\0 + TIFF. IFD0: Orientation(=6), GPS 포인터. GPS IFD: 위도 방향 "N", 위도 RATIONAL 3개.
     */
    static byte[] exifWithGps(ByteOrder order) {
        ByteBuffer tiff = ByteBuffer.allocate(8 + 2 + 2 * 12 + 4 + 2 + 2 * 12 + 4 + 24).order(order);
        tiff.put(order == ByteOrder.BIG_ENDIAN ? new byte[] {'M', 'M'} : new byte[] {'I', 'I'});
        tiff.putShort((short) 42).putInt(8);
        int gpsIfd = 8 + 2 + 2 * 12 + 4;
        int latitudeValues = gpsIfd + 2 + 2 * 12 + 4;
        // IFD0
        tiff.putShort((short) 2);
        tiff.putShort((short) 0x0112).putShort((short) 3).putInt(1).putShort((short) ORIENTATION_RIGHT_TOP).putShort((short) 0);
        tiff.putShort((short) 0x8825).putShort((short) 4).putInt(1).putInt(gpsIfd);
        tiff.putInt(0);
        // GPS IFD
        tiff.putShort((short) 2);
        tiff.putShort((short) 0x0001).putShort((short) 2).putInt(2).put(new byte[] {'N', 0, 0, 0});
        tiff.putShort((short) 0x0002).putShort((short) 5).putInt(3).putInt(latitudeValues);
        tiff.putInt(0);
        for (int value : LATITUDE) {
            tiff.putInt(value);
        }
        return concat("Exif\0\0".getBytes(StandardCharsets.ISO_8859_1), tiff.array());
    }

    static byte[] latitudeBytes(ByteOrder order) {
        ByteBuffer buffer = ByteBuffer.allocate(24).order(order);
        for (int value : LATITUDE) {
            buffer.putInt(value);
        }
        return buffer.array();
    }

    /** 정리된 jpg에서 EXIF TIFF를 찾아 IFD0 첫 항목(Orientation) 값을 읽는다. */
    static int orientationOf(byte[] jpeg, ByteOrder order) {
        ByteBuffer tiff = tiffOf(jpeg, order);
        assertThat(tiff.getShort(10) & 0xFFFF).isEqualTo(0x0112);
        return tiff.getShort(10 + 8) & 0xFFFF;
    }

    static int gpsEntryCountOf(byte[] jpeg, ByteOrder order) {
        ByteBuffer tiff = tiffOf(jpeg, order);
        int gpsIfd = tiff.getInt(10 + 12 + 8);
        return tiff.getShort(gpsIfd) & 0xFFFF;
    }

    static ByteBuffer tiffOf(byte[] jpeg, ByteOrder order) {
        int exif = indexOf(jpeg, "Exif\0\0".getBytes(StandardCharsets.ISO_8859_1));
        assertThat(exif).as("EXIF가 남아 있어야 한다").isPositive();
        return ByteBuffer.wrap(jpeg, exif + 6, jpeg.length - exif - 6).slice().order(order);
    }

    // ---------- 도우미 ----------

    static byte[] clean(byte[] content, ImageType type) throws ImageMetadataCleaner.MalformedImageException {
        return ImageMetadataCleaner.removeLocation(content, type);
    }

    static byte[] realJpeg() throws IOException {
        return write(new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB), "jpg");
    }

    static byte[] realPng() throws IOException {
        return write(new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB), "png");
    }

    static byte[] write(BufferedImage image, String format) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }

    static byte[] app1(byte[] payload) {
        return segment(0xE1, payload);
    }

    static byte[] segment(int marker, byte[] payload) {
        int length = payload.length + 2;
        return concat(new byte[] {(byte) 0xFF, (byte) marker, (byte) (length >>> 8), (byte) length}, payload);
    }

    static byte[] insertAfterSoi(byte[] jpeg, byte[] segments) {
        return concat(Arrays.copyOfRange(jpeg, 0, 2), segments, Arrays.copyOfRange(jpeg, 2, jpeg.length));
    }

    static byte[] tail(byte[] data, int length) {
        return Arrays.copyOfRange(data, data.length - length, data.length);
    }

    static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }

    static int indexOf(byte[] data, byte[] target) {
        outer:
        for (int i = 0; i <= data.length - target.length; i++) {
            for (int j = 0; j < target.length; j++) {
                if (data[i + j] != target[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }
}

package ng.servicehub.backend;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

import javax.imageio.ImageIO;

/** Real (and deliberately bad) image files for upload tests. */
public final class TestImages {

	private TestImages() {
	}

	public static byte[] png(int width, int height) {
		return encode(picture(width, height, BufferedImage.TYPE_INT_ARGB), "png");
	}

	public static byte[] jpeg(int width, int height) {
		return encode(picture(width, height, BufferedImage.TYPE_INT_RGB), "jpg");
	}

	/**
	 * A JPEG with an EXIF block (APP1) holding the given text, like a phone photo
	 * that records where it was taken.
	 */
	public static byte[] jpegWithExif(int width, int height, String secret) {
		byte[] jpeg = jpeg(width, height);
		byte[] payload = ("Exif\0\0" + secret).getBytes(StandardCharsets.ISO_8859_1);
		int length = payload.length + 2;
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write(jpeg, 0, 2); // SOI
		out.write(0xFF);
		out.write(0xE1); // APP1
		out.write((length >> 8) & 0xFF);
		out.write(length & 0xFF);
		out.writeBytes(payload);
		out.write(jpeg, 2, jpeg.length - 2);
		return out.toByteArray();
	}

	/** A PNG whose header claims a huge size (a "decompression bomb"). */
	public static byte[] pngClaiming(int width, int height) {
		byte[] png = png(200, 200).clone();
		// IHDR width/height start at byte 16 (after the 8-byte signature, length and "IHDR").
		writeInt(png, 16, width);
		writeInt(png, 20, height);
		return png;
	}

	/**
	 * A minimal WebP (VP8X + VP8L header + an EXIF chunk). Only the container
	 * and headers are realistic, which is what the server can check for WebP.
	 */
	public static byte[] webpWithExif(int width, int height, String secret) {
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		body.writeBytes("WEBP".getBytes(StandardCharsets.US_ASCII));
		byte[] vp8x = new byte[10];
		vp8x[0] = 0x08; // "has EXIF"
		write24(vp8x, 4, width - 1);
		write24(vp8x, 7, height - 1);
		chunk(body, "VP8X", vp8x);
		byte[] vp8l = new byte[8];
		vp8l[0] = 0x2F;
		int bits = (width - 1) | ((height - 1) << 14);
		vp8l[1] = (byte) bits;
		vp8l[2] = (byte) (bits >> 8);
		vp8l[3] = (byte) (bits >> 16);
		vp8l[4] = (byte) (bits >> 24);
		chunk(body, "VP8L", vp8l);
		chunk(body, "EXIF", secret.getBytes(StandardCharsets.US_ASCII));
		byte[] content = body.toByteArray();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.writeBytes("RIFF".getBytes(StandardCharsets.US_ASCII));
		byte[] size = new byte[4];
		writeLe32(size, 0, content.length);
		out.writeBytes(size);
		out.writeBytes(content);
		return out.toByteArray();
	}

	private static BufferedImage picture(int width, int height, int type) {
		BufferedImage image = new BufferedImage(width, height, type);
		Graphics2D g = image.createGraphics();
		g.setColor(new Color(8, 122, 75));
		g.fillRect(0, 0, width, height);
		g.setColor(Color.WHITE);
		g.fillOval(width / 4, height / 4, width / 2, height / 2);
		g.dispose();
		return image;
	}

	private static byte[] encode(BufferedImage image, String format) {
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(image, format, out);
			return out.toByteArray();
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private static void chunk(ByteArrayOutputStream out, String fourcc, byte[] data) {
		out.writeBytes(fourcc.getBytes(StandardCharsets.US_ASCII));
		byte[] size = new byte[4];
		writeLe32(size, 0, data.length);
		out.writeBytes(size);
		out.writeBytes(data);
		if ((data.length & 1) == 1) out.write(0);
	}

	private static void writeInt(byte[] b, int at, int value) {
		b[at] = (byte) (value >> 24);
		b[at + 1] = (byte) (value >> 16);
		b[at + 2] = (byte) (value >> 8);
		b[at + 3] = (byte) value;
	}

	private static void write24(byte[] b, int at, int value) {
		b[at] = (byte) value;
		b[at + 1] = (byte) (value >> 8);
		b[at + 2] = (byte) (value >> 16);
	}

	private static void writeLe32(byte[] b, int at, int value) {
		write24(b, at, value);
		b[at + 3] = (byte) (value >> 24);
	}
}

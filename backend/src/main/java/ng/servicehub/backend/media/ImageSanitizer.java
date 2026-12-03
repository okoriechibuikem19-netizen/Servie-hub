package ng.servicehub.backend.media;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

import ng.servicehub.backend.error.ApiException;

/**
 * Checks that an upload is a real, reasonably sized image and removes its
 * hidden metadata (EXIF, which can include the GPS location where the photo
 * was taken, camera serials, names) before it is stored.
 *
 * - JPEG and PNG: dimensions are read from the header first (so a tiny file
 *   that would decode to billions of pixels is refused before decoding), then
 *   the pixels are decoded and written to a brand-new file. Only the picture
 *   survives.
 * - WebP: Java cannot decode WebP, so the RIFF container is checked, its
 *   dimensions are read from the VP8/VP8L/VP8X header, and the EXIF and XMP
 *   chunks are removed. (Moderation, below, is the check on what it shows.)
 */
final class ImageSanitizer {

	static final int MIN_SIDE = 100;
	static final int MAX_SIDE = 8000;
	static final long MAX_PIXELS = 40_000_000L;

	record Clean(byte[] bytes, int width, int height) {
	}

	private ImageSanitizer() {
	}

	static Clean clean(byte[] bytes, ImageType type) {
		return type == ImageType.WEBP ? webp(bytes) : reencode(bytes, type);
	}

	// ----- JPEG / PNG -------------------------------------------------------------

	private static Clean reencode(byte[] bytes, ImageType type) {
		BufferedImage image;
		try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
			Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
			if (in == null || !readers.hasNext()) throw unreadable();
			ImageReader reader = readers.next();
			try {
				reader.setInput(in, true, true); // ignore metadata while reading
				checkSize(reader.getWidth(0), reader.getHeight(0));
				image = reader.read(0);
			}
			finally {
				reader.dispose();
			}
		}
		catch (IOException | RuntimeException ex) {
			if (ex instanceof ApiException api) throw api;
			throw unreadable();
		}
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			if (type == ImageType.JPEG) {
				writeJpeg(withoutAlpha(image), out);
			}
			else if (!ImageIO.write(image, "png", out)) {
				throw unreadable();
			}
			return new Clean(out.toByteArray(), image.getWidth(), image.getHeight());
		}
		catch (IOException ex) {
			throw unreadable();
		}
	}

	private static void writeJpeg(BufferedImage image, ByteArrayOutputStream out) throws IOException {
		ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
		try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
			writer.setOutput(ios);
			ImageWriteParam param = writer.getDefaultWriteParam();
			param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			param.setCompressionQuality(0.88f);
			writer.write(null, new IIOImage(image, null, null), param); // null metadata: nothing copied over
		}
		finally {
			writer.dispose();
		}
	}

	private static BufferedImage withoutAlpha(BufferedImage image) {
		if (image.getType() == BufferedImage.TYPE_INT_RGB || image.getType() == BufferedImage.TYPE_3BYTE_BGR) return image;
		BufferedImage rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
		Graphics2D g = rgb.createGraphics();
		g.setColor(java.awt.Color.WHITE);
		g.fillRect(0, 0, image.getWidth(), image.getHeight());
		g.drawImage(image, 0, 0, null);
		g.dispose();
		return rgb;
	}

	// ----- WebP ---------------------------------------------------------------------

	private static Clean webp(byte[] b) {
		if (b.length < 20 || !ascii(b, 0, "RIFF") || !ascii(b, 8, "WEBP")) throw unreadable();
		ByteArrayOutputStream chunks = new ByteArrayOutputStream();
		int width = -1;
		int height = -1;
		int pos = 12;
		while (pos + 8 <= b.length) {
			String fourcc = new String(b, pos, 4, java.nio.charset.StandardCharsets.US_ASCII);
			long size = Integer.toUnsignedLong(le32(b, pos + 4));
			long padded = size + (size & 1);
			if (pos + 8 + size > b.length) throw unreadable();
			int dataStart = pos + 8;
			switch (fourcc) {
				case "VP8X" -> {
					if (size < 10) throw unreadable();
					width = 1 + le24(b, dataStart + 4);
					height = 1 + le24(b, dataStart + 7);
					b = b.clone();
					b[dataStart] &= (byte) ~0x0C; // clear the "has EXIF" (0x08) and "has XMP" (0x04) flags
				}
				case "VP8 " -> {
					if (size < 10 || (b[dataStart + 3] & 0xFF) != 0x9D || (b[dataStart + 4] & 0xFF) != 0x01 || (b[dataStart + 5] & 0xFF) != 0x2A) throw unreadable();
					if (width < 0) {
						width = le16(b, dataStart + 6) & 0x3FFF;
						height = le16(b, dataStart + 8) & 0x3FFF;
					}
				}
				case "VP8L" -> {
					if (size < 5 || (b[dataStart] & 0xFF) != 0x2F) throw unreadable();
					if (width < 0) {
						int bits = le32(b, dataStart + 1);
						width = 1 + (bits & 0x3FFF);
						height = 1 + ((bits >>> 14) & 0x3FFF);
					}
				}
				default -> { }
			}
			if (!fourcc.equals("EXIF") && !fourcc.equals("XMP ")) {
				chunks.write(b, pos, (int) Math.min(8 + padded, b.length - pos));
			}
			pos += (int) (8 + padded);
		}
		if (width < 1 || height < 1) throw unreadable();
		checkSize(width, height);
		byte[] body = chunks.toByteArray();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.writeBytes("RIFF".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
		int riffSize = 4 + body.length;
		out.write(riffSize & 0xFF);
		out.write((riffSize >> 8) & 0xFF);
		out.write((riffSize >> 16) & 0xFF);
		out.write((riffSize >> 24) & 0xFF);
		out.writeBytes("WEBP".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
		out.writeBytes(body);
		return new Clean(out.toByteArray(), width, height);
	}

	// ----- helpers ---------------------------------------------------------------------

	private static void checkSize(int width, int height) {
		if (width < MIN_SIDE || height < MIN_SIDE) throw ApiException.field("file", "The image is too small. Use a photo at least 100 × 100 pixels.");
		if (width > MAX_SIDE || height > MAX_SIDE || (long) width * height > MAX_PIXELS) {
			throw ApiException.field("file", "The image is too large in pixels. Use a photo up to 8000 × 8000.");
		}
	}

	private static ApiException unreadable() {
		return ApiException.field("file", "This image could not be opened. Try another JPG, PNG or WebP photo.");
	}

	private static boolean ascii(byte[] b, int at, String text) {
		for (int i = 0; i < text.length(); i++) if (b[at + i] != text.charAt(i)) return false;
		return true;
	}

	private static int le16(byte[] b, int at) {
		return (b[at] & 0xFF) | (b[at + 1] & 0xFF) << 8;
	}

	private static int le24(byte[] b, int at) {
		return le16(b, at) | (b[at + 2] & 0xFF) << 16;
	}

	private static int le32(byte[] b, int at) {
		return le24(b, at) | (b[at + 3] & 0xFF) << 24;
	}
}

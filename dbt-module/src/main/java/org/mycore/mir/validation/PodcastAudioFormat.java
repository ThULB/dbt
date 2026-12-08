/*
 * This file is part of ***  M y C o R e  ***
 * See https://www.mycore.de/ for details.
 *
 * MyCoRe is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * MyCoRe is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with MyCoRe.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.mycore.mir.validation;

import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public enum PodcastAudioFormat {
    MP3, AAC, WAV, UNSUPPORTED;

    private static final int[] MPEG_1_LAYER_3_BITRATES = {
        0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0
    };
    private static final int[] MPEG_2_LAYER_3_BITRATES = {
        0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0
    };
    private static final int[] SAMPLE_RATES = { 44100, 48000, 32000 };
    private static final Set<Integer> AAC_OBJECT_TYPES = Set.of(1, 2, 3, 4, 5, 6, 17, 19, 20, 22, 23, 29, 39);

    public static boolean hasAudioExtension(String name) {
        String lowerName = name.toLowerCase(Locale.ROOT);
        return lowerName.endsWith(".mp3") || lowerName.endsWith(".m4a") || lowerName.endsWith(".wav");
    }

    public boolean isSupported(String name) {
        String lowerName = name.toLowerCase(Locale.ROOT);
        return (this == MP3 && lowerName.endsWith(".mp3")) || (this == AAC && lowerName.endsWith(".m4a"));
    }

    public static boolean isWave(byte[] header) {
        return header.length >= 12 && "WAVE".equals(fourCC(ByteBuffer.wrap(header), 8))
            && Set.of("RIFF", "RIFX", "RF64", "BW64").contains(fourCC(ByteBuffer.wrap(header), 0));
    }

    public static PodcastAudioFormat detect(Path path) throws IOException {
        try (SeekableByteChannel file = Files.newByteChannel(path)) {
            if (file.size() < 12) {
                return UNSUPPORTED;
            }
            ByteBuffer header = read(file, 0, 12);
            if (isWave(header.array())) {
                return WAV;
            }
            if ("ftyp".equals(fourCC(header, 4))) {
                return isAacMp4(file) ? AAC : UNSUPPORTED;
            }
            return isMp3(file, header) ? MP3 : UNSUPPORTED;
        } catch (EOFException e) {
            return UNSUPPORTED;
        }
    }

    private static boolean isMp3(SeekableByteChannel file, ByteBuffer header) throws IOException {
        long offset = 0;
        if (header.get(0) == 'I' && header.get(1) == 'D' && header.get(2) == '3') {
            int length = 0;
            for (int i = 6; i < 10; i++) {
                int value = Byte.toUnsignedInt(header.get(i));
                if (value >= 128) {
                    return false;
                }
                length = (length << 7) | value;
            }
            offset = 10L + length + ((header.get(5) & 0x10) != 0 && header.get(3) == 4 ? 10 : 0);
        }
        int first = read(file, offset, Integer.BYTES).getInt();
        int frameLength = mp3FrameLength(first);
        if (frameLength == 0) {
            return false;
        }
        int second = read(file, offset + frameLength, Integer.BYTES).getInt();
        int secondLength = mp3FrameLength(second);
        // Version, layer and sample rate stay the same even for variable bitrate audio.
        return secondLength != 0 && (first & 0x1e0c00) == (second & 0x1e0c00)
            && offset + frameLength + secondLength <= file.size();
    }

    private static int mp3FrameLength(int header) {
        int version = (header >>> 19) & 3;
        int layer = (header >>> 17) & 3;
        int bitrate = (header >>> 12) & 15;
        int sampleRate = (header >>> 10) & 3;
        if ((header & 0xffe00000) != 0xffe00000 || version == 1 || layer != 1
            || sampleRate == 3 || bitrate == 0 || bitrate == 15) {
            return 0;
        }
        int rate = SAMPLE_RATES[sampleRate] >> (version == 3 ? 0 : version == 2 ? 1 : 2);
        int bitsPerSecond = (version == 3 ? MPEG_1_LAYER_3_BITRATES : MPEG_2_LAYER_3_BITRATES)[bitrate] * 1000;
        return (version == 3 ? 144 : 72) * bitsPerSecond / rate + ((header >>> 9) & 1);
    }

    private static boolean isAacMp4(SeekableByteChannel file) throws IOException {
        Box container = new Box("", 0, file.size());
        Box movie = findBox(file, container, "moov");
        Box mediaData = findBox(file, container, "mdat");
        if (movie == null || mediaData == null || mediaData.size() == 0) {
            return false;
        }
        boolean foundAudio = false;
        for (Box track : boxes(file, movie, "trak")) {
            Box media = findBox(file, track, "mdia");
            Box handler = findBox(file, media, "hdlr");
            if (handler == null || handler.size() < 12) {
                return false;
            }
            String type = fourCC(read(file, handler.start() + 8, 4), 0);
            if ("vide".equals(type)) {
                return false;
            }
            if ("soun".equals(type)) {
                Box samples = findBox(file, findBox(file, findBox(file, media, "minf"), "stbl"), "stsd");
                if (!hasAacEntries(file, samples)) {
                    return false;
                }
                foundAudio = true;
            }
        }
        return foundAudio;
    }

    private static boolean hasAacEntries(SeekableByteChannel file, Box samples) throws IOException {
        if (samples == null || samples.size() < 8) {
            return false;
        }
        long position = samples.start() + 8;
        int count = read(file, samples.start() + 4, Integer.BYTES).getInt();
        if (count <= 0) {
            return false;
        }
        for (int i = 0; i < count; i++) {
            Box entry = readBox(file, position, samples.end());
            if (!"mp4a".equals(entry.type()) || entry.size() < 28) {
                return false;
            }
            int version = read(file, entry.start() + 8, Short.BYTES).getShort();
            int headerLength = version == 0 ? 28 : version == 1 ? 44 : 0;
            if (headerLength == 0 || entry.size() < headerLength) {
                return false;
            }
            Box children = new Box("", entry.start() + headerLength, entry.end());
            Box descriptors = findBox(file, children, "esds");
            if (descriptors == null) {
                descriptors = findBox(file, findBox(file, children, "wave"), "esds");
            }
            if (descriptors == null || descriptors.size() <= 4 || descriptors.size() > 65536
                || !isAacDescriptor(read(file, descriptors.start() + 4, (int) descriptors.size() - 4))) {
                return false;
            }
            position = entry.end();
        }
        return position == samples.end();
    }

    private static boolean isAacDescriptor(ByteBuffer data) throws EOFException {
        ByteBuffer stream = descriptor(data, 3);
        if (stream == null || stream.remaining() < 3) {
            return false;
        }
        stream.getShort(); // ES identifier
        int flags = Byte.toUnsignedInt(stream.get());
        skip(stream, (flags & 0x80) != 0 ? 2 : 0);
        if ((flags & 0x40) != 0) {
            if (!stream.hasRemaining()) {
                return false;
            }
            skip(stream, Byte.toUnsignedInt(stream.get()));
        }
        skip(stream, (flags & 0x20) != 0 ? 2 : 0);
        ByteBuffer decoder = descriptor(stream, 4);
        if (decoder == null || decoder.remaining() < 13) {
            return false;
        }
        int objectType = Byte.toUnsignedInt(decoder.get());
        if (objectType >= 0x66 && objectType <= 0x68) {
            return true; // MPEG-2 AAC profiles
        }
        if (objectType != 0x40) {
            return false;
        }
        skip(decoder, 12);
        ByteBuffer config = descriptor(decoder, 5);
        if (config == null || config.remaining() < 2) {
            return false;
        }
        int bits = Short.toUnsignedInt(config.getShort());
        int audioObjectType = bits >>> 11;
        if (audioObjectType == 31) {
            audioObjectType = 32 + ((bits >>> 5) & 63);
        }
        return AAC_OBJECT_TYPES.contains(audioObjectType);
    }

    private static ByteBuffer descriptor(ByteBuffer data, int tag) throws EOFException {
        if (!data.hasRemaining() || Byte.toUnsignedInt(data.get()) != tag) {
            return null;
        }
        int size = 0;
        for (int i = 0; i < 4 && data.hasRemaining(); i++) {
            int value = Byte.toUnsignedInt(data.get());
            size = (size << 7) | (value & 127);
            if ((value & 128) == 0) {
                if (size > data.remaining()) {
                    throw new EOFException();
                }
                return data.slice(data.position(), size);
            }
        }
        throw new EOFException();
    }

    private static void skip(ByteBuffer data, int length) throws EOFException {
        if (length > data.remaining()) {
            throw new EOFException();
        }
        data.position(data.position() + length);
    }

    private static Box findBox(SeekableByteChannel file, Box parent, String type) throws IOException {
        if (parent != null) {
            for (long position = parent.start(); position < parent.end();) {
                Box box = readBox(file, position, parent.end());
                if (type.equals(box.type())) {
                    return box;
                }
                position = box.end();
            }
        }
        return null;
    }

    private static List<Box> boxes(SeekableByteChannel file, Box parent, String type) throws IOException {
        List<Box> matches = new ArrayList<>();
        for (long position = parent.start(); position < parent.end();) {
            Box box = readBox(file, position, parent.end());
            if (type.equals(box.type())) {
                matches.add(box);
            }
            position = box.end();
        }
        return matches;
    }

    private static Box readBox(SeekableByteChannel file, long position, long limit) throws IOException {
        if (limit - position < 8) {
            throw new EOFException();
        }
        ByteBuffer header = read(file, position, 8);
        long size = Integer.toUnsignedLong(header.getInt());
        int headerLength = 8;
        if (size == 1) {
            if (limit - position < 16) {
                throw new EOFException();
            }
            size = read(file, position + 8, Long.BYTES).getLong();
            headerLength = 16;
        } else if (size == 0) {
            size = limit - position;
        }
        if (size < headerLength || size > limit - position) {
            throw new EOFException();
        }
        return new Box(fourCC(header, 4), position + headerLength, position + size);
    }

    private static ByteBuffer read(SeekableByteChannel file, long position, int count) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(count);
        file.position(position);
        while (buffer.hasRemaining()) {
            if (file.read(buffer) < 0) {
                throw new EOFException();
            }
        }
        return buffer.flip();
    }

    private static String fourCC(ByteBuffer bytes, int offset) {
        return new String(bytes.array(), offset, 4, StandardCharsets.US_ASCII);
    }

    private record Box(String type, long start, long end) {
        long size() {
            return end - start;
        }
    }
}

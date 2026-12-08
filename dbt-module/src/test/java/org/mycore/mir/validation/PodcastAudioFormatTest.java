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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.jdom2.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mycore.common.MCRConstants;

class PodcastAudioFormatTest {

    @TempDir
    Path directory;

    @Test
    void acceptsMp3WithAnId3Tag() throws IOException {
        Path audio = write("episode.mp3", mp3());
        assertEquals(PodcastAudioFormat.MP3, PodcastAudioFormat.detect(audio));
        assertFalse(PodcastEpisodeAudioValidation.isAllowedUpload(audio, "episode.m4a"));
    }

    private static byte[] mp3() {
        byte[] file = new byte[10 + 2 * 417];
        ByteBuffer data = ByteBuffer.wrap(file);
        data.put(new byte[] { 'I', 'D', '3', 4, 0, 0, 0, 0, 0, 0 });
        data.putInt(10, 0xfffb9000).putInt(10 + 417, 0xfffb9000);
        return file;
    }

    @Test
    void legacyWaveCanOnlyRemainAsAnExistingMainFile() throws IOException {
        Path wave = write("renamed.mp3", "RIFF\0\0\0\0WAVE".getBytes(StandardCharsets.US_ASCII));
        assertEquals(PodcastAudioFormat.WAV, PodcastAudioFormat.detect(wave));
        assertFalse(PodcastEpisodeAudioValidation.isAllowedUpload(wave, "renamed.mp3"));
        assertFalse(PodcastEpisodeAudioValidation.isAllowedUpload(wave, "renamed.txt"));
    }

    @Test
    void selectsAudioEvenIfAnotherContentDerivateIsEmpty() throws IOException {
        Files.createDirectory(directory.resolve("empty"));
        Files.createDirectories(directory.resolve("files/media"));
        write("files/notes.txt", new byte[8]);
        write("files/media/episode.mp3", mp3());
        Element empty = content("empty", "");
        Element files = content("files", "notes.txt");

        for (List<Element> links : List.of(List.of(empty, files), List.of(files, empty))) {
            PodcastEpisodeAudio.Audio audio =
                PodcastEpisodeAudio.find(links, directory::resolve, false).audio().orElseThrow();
            assertEquals("files", audio.derivate());
            assertEquals("media/episode.mp3", audio.path());
        }
    }

    @Test
    void prefersSupportedAudioToLegacyWaveAndRejectsLegacyWaveForNewEpisodes() throws IOException {
        Files.createDirectory(directory.resolve("old"));
        Files.createDirectory(directory.resolve("new"));
        write("old/episode.wav", "RIFF\0\0\0\0WAVE".getBytes(StandardCharsets.US_ASCII));
        write("new/episode.mp3", mp3());
        Element legacy = content("old", "episode.wav");
        Element current = content("new", "episode.mp3");

        assertEquals(PodcastEpisodeAudioValidation.UNSUPPORTED_AUDIO,
            PodcastEpisodeAudio.find(List.of(legacy), directory::resolve, false).error());
        assertEquals(PodcastAudioFormat.WAV,
            PodcastEpisodeAudio.find(List.of(legacy), directory::resolve, true).audio().orElseThrow().format());
        assertEquals("new", PodcastEpisodeAudio.find(List.of(legacy, current), directory::resolve, true)
            .audio().orElseThrow().derivate());
    }

    private static Element content(String id, String main) {
        return new Element("derobject").setAttribute("href", id, MCRConstants.XLINK_NAMESPACE)
            .addContent(new Element("maindoc").setText(main));
    }

    @Test
    void acceptsAacButRejectsVideoAndOtherCodecs() throws IOException {
        Path aac = write("episode.m4a", movie(track("soun", sampleDescription(2))));
        assertEquals(PodcastAudioFormat.AAC, PodcastAudioFormat.detect(aac));

        Path video = write("video.m4a", movie(track("soun", sampleDescription(2)), track("vide", new byte[0])));
        assertEquals(PodcastAudioFormat.UNSUPPORTED, PodcastAudioFormat.detect(video));

        Path nonAac = write("other.m4a", movie(track("soun", sampleDescription(8))));
        assertEquals(PodcastAudioFormat.UNSUPPORTED, PodcastAudioFormat.detect(nonAac));
    }

    @Test
    void rejectsAnEmptyMainFileAndAnExtensionWithoutAudio() throws IOException {
        Path empty = write("empty.m4a", new byte[0]);
        Path image = write("image.mp3", "not audio!".getBytes(StandardCharsets.US_ASCII));
        assertFalse(PodcastEpisodeAudioValidation.isAllowedUpload(empty, "empty.m4a"));
        assertFalse(PodcastEpisodeAudioValidation.isAllowedUpload(image, "image.mp3"));
        assertTrue(PodcastEpisodeAudioValidation.isAllowedUpload(image, "transcript.txt"));
    }

    private Path write(String name, byte[] data) throws IOException {
        return Files.write(directory.resolve(name), data);
    }

    private static byte[] movie(byte[]... tracks) {
        return join(box("ftyp", "M4A ".getBytes(StandardCharsets.US_ASCII)), box("mdat", new byte[8]),
            box("moov", tracks));
    }

    private static byte[] track(String handler, byte[] samples) {
        return box("trak", box("mdia",
            box("hdlr", new byte[8], handler.getBytes(StandardCharsets.US_ASCII)),
            box("minf", box("stbl", samples))));
    }

    private static byte[] sampleDescription(int audioObjectType) {
        byte[] aacSpecificConfig = { 5, 2, (byte) (audioObjectType << 3), 0x10 };
        byte[] decoderConfig = join(new byte[] { 4, 17, 0x40 }, new byte[12], aacSpecificConfig);
        byte[] streamDescriptor = join(new byte[] { 3, 22, 0, 1, 0 }, decoderConfig);
        return box("stsd", new byte[] { 0, 0, 0, 0, 0, 0, 0, 1 },
            box("mp4a", new byte[28], box("esds", new byte[4], streamDescriptor)));
    }

    private static byte[] box(String type, byte[]... contents) {
        byte[] payload = join(contents);
        return ByteBuffer.allocate(8 + payload.length).putInt(8 + payload.length)
            .put(type.getBytes(StandardCharsets.US_ASCII)).put(payload).array();
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            bytes.writeBytes(part);
        }
        return bytes.toByteArray();
    }
}

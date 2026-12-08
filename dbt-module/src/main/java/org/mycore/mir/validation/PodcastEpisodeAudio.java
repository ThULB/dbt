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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jdom2.Element;
import org.mycore.common.MCRConstants;
import org.mycore.datamodel.metadata.MCRObjectID;
import org.mycore.datamodel.niofs.MCRPath;

final class PodcastEpisodeAudio {

    private static final Logger LOGGER = LogManager.getLogger();

    private PodcastEpisodeAudio() {
    }

    static Result find(MCRObjectID id, boolean allowLegacyWave) {
        return find(contentDerivates(MIRStructureValidator.getExpandedStructure(id)),
            derivate -> MCRPath.getPath(derivate, "/"), allowLegacyWave);
    }

    static List<Element> contentDerivates(Element structure) {
        Element links = structure.getChild("derobjects");
        return links == null ? List.of() : links.getChildren("derobject").stream()
            .filter(link -> link.getChildren("classification").stream()
                .anyMatch(category -> "derivate_types".equals(category.getAttributeValue("classid"))
                    && "content".equals(category.getAttributeValue("categid"))))
            .toList();
    }

    static Result find(List<Element> content, Function<String, Path> rootFor, boolean allowLegacyWave) {
        if (content.isEmpty()) {
            return Result.invalid(PodcastEpisodeAudioValidation.CONTENT_REQUIRED);
        }

        Audio legacy = null;
        boolean hasFiles = false;
        for (Element link : content) {
            String id = link.getAttributeValue("href", MCRConstants.XLINK_NAMESPACE);
            Path root = rootFor.apply(id);
            if (!Files.isDirectory(root)) {
                continue;
            }

            try {
                String main = link.getChildText("maindoc");
                Path relative = main == null || main.isBlank() ? null : Path.of(main.replaceFirst("^/+", "")).normalize();
                Path mainFile = relative == null || relative.startsWith("..") ? null : root.resolve(relative.toString());
                if (mainFile != null && Files.isRegularFile(mainFile)) {
                    hasFiles = true;
                    Audio candidate = inspect(id, root, mainFile);
                    if (candidate.supported()) {
                        return Result.found(candidate);
                    }
                    if (allowLegacyWave && legacy == null && candidate.format() == PodcastAudioFormat.WAV) {
                        legacy = candidate;
                    }
                }

                List<Path> files;
                try (Stream<Path> paths = Files.walk(root)) {
                    files = paths.filter(Files::isRegularFile).filter(path -> !path.equals(mainFile)).sorted().toList();
                }
                hasFiles |= !files.isEmpty();
                for (Path file : files) {
                    if (!PodcastAudioFormat.hasAudioExtension(file.getFileName().toString())) {
                        continue;
                    }
                    Audio candidate = inspect(id, root, file);
                    if (candidate.supported()) {
                        return Result.found(candidate);
                    }
                    if (allowLegacyWave && legacy == null && candidate.format() == PodcastAudioFormat.WAV) {
                        legacy = candidate;
                    }
                }
            } catch (IOException | UncheckedIOException e) {
                LOGGER.warn("Unable to read podcast files from {}", id, e);
                hasFiles = true;
            }
        }

        if (legacy != null) {
            return Result.found(legacy);
        }
        return Result.invalid(hasFiles ? PodcastEpisodeAudioValidation.UNSUPPORTED_AUDIO
            : PodcastEpisodeAudioValidation.AUDIO_REQUIRED);
    }

    private static Audio inspect(String id, Path root, Path file) {
        String relative = file instanceof MCRPath mcrPath ? mcrPath.getOwnerRelativePath().replaceFirst("^/", "")
            : root.relativize(file).toString();
        try {
            return new Audio(id, file, relative, PodcastAudioFormat.detect(file));
        } catch (IOException e) {
            LOGGER.warn("Unable to inspect podcast audio {}", file, e);
            return new Audio(id, file, relative, PodcastAudioFormat.UNSUPPORTED);
        }
    }

    record Audio(String derivate, Path file, String path, PodcastAudioFormat format) {
        boolean supported() {
            return format.isSupported(path);
        }
    }

    record Result(Optional<Audio> audio, String error) {
        static Result found(Audio audio) {
            return new Result(Optional.of(audio), "");
        }

        static Result invalid(String key) {
            return new Result(Optional.empty(), key);
        }
    }
}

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
import java.nio.file.Files;
import java.util.Optional;

import javax.xml.transform.Source;
import javax.xml.transform.URIResolver;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.transform.JDOMSource;
import org.mycore.datamodel.metadata.MCRObjectID;

public class PodcastEpisodeAudioResolver implements URIResolver {

    private static final Logger LOGGER = LogManager.getLogger();

    @Override
    public Source resolve(String href, String base) {
        String id = href.substring(href.indexOf(':') + 1);
        Element result = new Element("podcastAudio");
        if (!MCRObjectID.isValid(id)) {
            return new JDOMSource(new Document(result));
        }
        MCRObjectID objectId = MCRObjectID.getInstance(id);
        Optional<PodcastEpisodeAudio.Audio> selected =
            PodcastEpisodeAudio.find(objectId, PodcastEpisodeAudioValidation.isPublishedEpisode(objectId)).audio();
        if (selected.isPresent()) {
            PodcastEpisodeAudio.Audio audio = selected.get();
            try {
                long length = Files.size(audio.file());
                result.setAttribute("derivate", audio.derivate()).setAttribute("path", audio.path())
                    .setAttribute("length", Long.toString(length))
                    .setAttribute("type", switch (audio.format()) {
                        case MP3 -> "audio/mpeg";
                        case AAC -> "audio/mp4";
                        case WAV -> "audio/x-wav";
                        case UNSUPPORTED -> throw new IllegalStateException("Unsupported podcast audio");
                    });
            } catch (IOException e) {
                LOGGER.warn("Unable to read the podcast enclosure for {}", id, e);
            }
        }
        return new JDOMSource(new Document(result));
    }
}

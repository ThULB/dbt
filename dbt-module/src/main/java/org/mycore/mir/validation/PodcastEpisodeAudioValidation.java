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
import java.nio.file.Path;
import java.util.List;

import org.mycore.datamodel.classifications2.MCRCategoryID;
import org.mycore.datamodel.metadata.MCRDerivate;
import org.mycore.datamodel.metadata.MCRMetaClassification;
import org.mycore.datamodel.metadata.MCRMetadataManager;
import org.mycore.datamodel.metadata.MCRObject;
import org.mycore.datamodel.metadata.MCRObjectID;
import org.mycore.datamodel.metadata.validator.MCRObjectValidator;
import org.mycore.datamodel.metadata.validator.MCRValidationResult;
import org.mycore.mods.MCRMODSWrapper;
import org.mycore.services.i18n.MCRTranslation;

public final class PodcastEpisodeAudioValidation extends MCRObjectValidator {

    public static final String CONTENT_REQUIRED = "mir.validation.podcast_episode.content";
    public static final String AUDIO_REQUIRED = "mir.validation.podcast_episode.audio.missing";
    public static final String UNSUPPORTED_AUDIO = "mir.validation.podcast_episode.audio.unsupported";

    private static final String EPISODE_GENRE = "http://www.mycore.org/classifications/mir_genres#podcast_episode";
    private static final MCRCategoryID PUBLISHED = new MCRCategoryID("state", "published");

    @Override
    public MCRValidationResult validate(MCRObject object) {
        if (!isPublishedEpisode(object)) {
            return MCRValidationResult.VALID;
        }
        MCRObjectID id = object.getId();
        PodcastEpisodeAudio.Result result = PodcastEpisodeAudio.find(id, isPublishedEpisode(id));
        return result.audio().isPresent() ? MCRValidationResult.VALID : invalid(result.error());
    }

    static boolean isPublishedEpisode(MCRObjectID id) {
        return MCRMetadataManager.exists(id) && isPublishedEpisode(MCRMetadataManager.retrieveMCRObject(id));
    }

    static boolean isEpisode(MCRObject object) {
        return object != null && "mods".equals(object.getId().getTypeId()) && new MCRMODSWrapper(object)
            .getElement("mods:genre[@type='intern' and @valueURI='" + EPISODE_GENRE + "']") != null;
    }

    static boolean isPublishedEpisode(MCRObject object) {
        return isEpisode(object) && PUBLISHED.equals(object.getService().getState());
    }

    static boolean isContent(List<MCRMetaClassification> classifications) {
        return classifications.stream().anyMatch(category ->
            "derivate_types".equals(category.getClassId()) && "content".equals(category.getCategId()));
    }

    public static boolean isPodcastContent(MCRDerivate derivate) {
        return isContent(derivate.getDerivate().getClassifications()) && isEpisode(derivate.getOwnerID());
    }

    static boolean isEpisode(MCRObjectID id) {
        return MCRMetadataManager.exists(id) && isEpisode(MCRMetadataManager.retrieveMCRObject(id));
    }

    private static MCRValidationResult invalid(String key) {
        return new MCRValidationResult() {
            @Override
            public boolean isValid() {
                return false;
            }

            @Override
            public String getMessage() {
                return MCRTranslation.translate(key);
            }
        };
    }

    static boolean isAllowedUpload(Path source, String name) throws IOException {
        PodcastAudioFormat format = PodcastAudioFormat.detect(source);
        return format != PodcastAudioFormat.WAV && (!PodcastAudioFormat.hasAudioExtension(name)
            || format.isSupported(name));
    }
}

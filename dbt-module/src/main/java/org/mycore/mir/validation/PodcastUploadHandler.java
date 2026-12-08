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
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.mycore.common.config.MCRConfiguration2;
import org.mycore.datamodel.metadata.MCRDerivate;
import org.mycore.datamodel.metadata.MCRMetaClassification;
import org.mycore.datamodel.metadata.MCRMetadataManager;
import org.mycore.datamodel.metadata.MCRObjectID;
import org.mycore.webtools.upload.MCRDefaultUploadHandler;
import org.mycore.webtools.upload.MCRFileUploadBucket;
import org.mycore.webtools.upload.MCRUploadHandler;
import org.mycore.webtools.upload.exception.MCRInvalidFileException;
import org.mycore.webtools.upload.exception.MCRInvalidUploadParameterException;
import org.mycore.webtools.upload.exception.MCRMissingParameterException;
import org.mycore.webtools.upload.exception.MCRUploadException;
import org.mycore.webtools.upload.exception.MCRUploadForbiddenException;
import org.mycore.webtools.upload.exception.MCRUploadServerException;

public class PodcastUploadHandler implements MCRUploadHandler {
    private final MCRDefaultUploadHandler delegate = new MCRDefaultUploadHandler();

    @Override
    public String begin(Map<String, List<String>> parameters)
        throws MCRUploadForbiddenException, MCRMissingParameterException, MCRInvalidUploadParameterException {
        return delegate.begin(parameters);
    }

    @Override
    public void validateFileMetadata(String name, long size) throws MCRInvalidFileException {
        delegate.validateFileMetadata(name, size);
    }

    @Override
    public URI commit(MCRFileUploadBucket bucket) throws MCRUploadException {
        MCRObjectID target = MCRDefaultUploadHandler.getObjectID(bucket.getParameters());
        MCRDerivate derivate = MCRDerivate.OBJECT_TYPE.equals(target.getTypeId())
            ? MCRMetadataManager.retrieveMCRDerivate(target) : null;
        if (derivate == null ? isNewPodcastContent(bucket, target)
            : PodcastEpisodeAudioValidation.isPodcastContent(derivate)) {
            validateFiles(bucket.getRoot());
        }
        return delegate.commit(bucket);
    }

    private static boolean isNewPodcastContent(MCRFileUploadBucket bucket, MCRObjectID target) {
        List<MCRMetaClassification> categories = MCRDefaultUploadHandler.getClassifications(bucket.getParameters());
        boolean content = categories.isEmpty()
            ? MCRConfiguration2.getString("MCR.MCRDerivateDefaultClassEventHandler.DefaultCategories")
                .map(MCRConfiguration2::splitValue).map(defaults -> defaults.anyMatch("derivate_types:content"::equals))
                .orElse(true)
            : PodcastEpisodeAudioValidation.isContent(categories);
        return content && PodcastEpisodeAudioValidation.isEpisode(target);
    }

    private static void validateFiles(Path root) throws MCRUploadException {
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path file : (Iterable<Path>) paths.filter(Files::isRegularFile)::iterator) {
                String relative = root.relativize(file).toString();
                if (!PodcastEpisodeAudioValidation.isAllowedUpload(file, relative)) {
                    throw new MCRInvalidFileException(relative, PodcastEpisodeAudioValidation.UNSUPPORTED_AUDIO, true);
                }
            }
        } catch (IOException e) {
            throw new MCRUploadServerException("mcr.upload.import.failed", e);
        }
    }
}

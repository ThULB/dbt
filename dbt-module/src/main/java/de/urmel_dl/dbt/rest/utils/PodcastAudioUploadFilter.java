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

package de.urmel_dl.dbt.rest.utils;

import static org.mycore.restapi.v2.MCRRestAuthorizationFilter.PARAM_DERID;
import static org.mycore.restapi.v2.MCRRestAuthorizationFilter.PARAM_DER_PATH;

import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

import org.apache.commons.io.input.BoundedInputStream;
import org.mycore.common.config.MCRConfiguration2;
import org.mycore.datamodel.metadata.MCRDerivate;
import org.mycore.datamodel.metadata.MCRMetadataManager;
import org.mycore.datamodel.metadata.MCRObjectID;
import org.mycore.mir.validation.PodcastAudioFormat;
import org.mycore.mir.validation.PodcastEpisodeAudioValidation;
import org.mycore.restapi.v2.MCRRestDerivateContents;
import org.mycore.services.i18n.MCRTranslation;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.ext.Provider;

@Provider
public class PodcastAudioUploadFilter implements ContainerRequestFilter, ContainerResponseFilter {

    private static final String VALIDATED_UPLOAD = PodcastAudioUploadFilter.class.getName() + ".upload";

    @Context
    private ResourceInfo resource;

    @Override
    public void filter(ContainerRequestContext request) throws IOException {
        if (!HttpMethod.PUT.equals(request.getMethod()) || resource.getResourceClass() != MCRRestDerivateContents.class
            || "true".equalsIgnoreCase(request.getHeaderString("X-MCR-IsDirectory"))) {
            return;
        }

        var parameters = request.getUriInfo().getPathParameters();
        String id = parameters.getFirst(PARAM_DERID);
        String name = parameters.getFirst(PARAM_DER_PATH);
        if (!MCRObjectID.isValid(id) || name == null || name.isBlank()) {
            return;
        }
        MCRObjectID derivateId = MCRObjectID.getInstance(id);
        if (!MCRMetadataManager.exists(derivateId)) {
            return;
        }
        MCRDerivate derivate = MCRMetadataManager.retrieveMCRDerivate(derivateId);
        if (!PodcastEpisodeAudioValidation.isPodcastContent(derivate)) {
            return;
        }

        PushbackInputStream input = new PushbackInputStream(request.getEntityStream(), 12);
        byte[] prefix = input.readNBytes(12);
        if (PodcastAudioFormat.isWave(prefix) || name.toLowerCase(Locale.ROOT).endsWith(".wav")) {
            throw unsupportedAudio();
        }

        input.unread(prefix);
        if (PodcastAudioFormat.hasAudioExtension(name)) {
            validateAudio(request, input, name);
        } else {
            request.setEntityStream(input);
        }
    }

    private static void validateAudio(ContainerRequestContext request, InputStream input, String name)
        throws IOException {
        long maxSize = MCRConfiguration2.getOrThrow("MCR.FileUpload.MaxSize", Long::parseLong);
        Path location = MCRConfiguration2.getOrThrow("MCR.FileUpload.TempStoragePath", Path::of);
        Path file = Files.createTempFile(location, "podcast-audio-", ".upload");
        boolean forwarded = false;
        try {
            BoundedInputStream limited = BoundedInputStream.builder()
                .setInputStream(input).setMaxCount(maxSize + 1).setPropagateClose(false).get();
            if (Files.copy(limited, file, StandardCopyOption.REPLACE_EXISTING) > maxSize) {
                throw new BadRequestException("Maximum upload size (" + maxSize + " bytes) exceeded.");
            }
            if (!PodcastAudioFormat.detect(file).isSupported(name)) {
                throw unsupportedAudio();
            }
            request.setEntityStream(Files.newInputStream(file));
            request.setProperty(VALIDATED_UPLOAD, file);
            forwarded = true;
        } finally {
            if (!forwarded) {
                Files.deleteIfExists(file);
            }
        }
    }

    @Override
    public void filter(ContainerRequestContext request, ContainerResponseContext response) throws IOException {
        if (request.getProperty(VALIDATED_UPLOAD) instanceof Path file) {
            try {
                request.getEntityStream().close();
            } finally {
                Files.deleteIfExists(file);
            }
        }
    }

    private static BadRequestException unsupportedAudio() {
        return new BadRequestException(MCRTranslation.translate(PodcastEpisodeAudioValidation.UNSUPPORTED_AUDIO));
    }
}

/*
 * Copyright 2026 Martynas Jusevičius <martynas@atomgraph.com>.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.atomgraph.core.exception;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;

/**
 * An endpoint answered a client request with a status other than success.
 *
 * Thrown by the client, which reports what the endpoint said; deciding what that means for the response a server
 * gives its own caller is the server's. Deliberately not a <code>WebApplicationException</code>: one of those carries
 * a response, and thrown uncaught from a resource method it would be sent to the caller as-is, the endpoint's status
 * passing for the server's own.
 *
 * @author Martynas Jusevičius {@literal <martynas@atomgraph.com>}
 */
public class UpstreamResponseException extends RuntimeException
{

    private final URI uri;
    private final Response.StatusType status;
    private final MediaType mediaType;

    /**
     * Constructs exception.
     *
     * @param uri the endpoint URI
     * @param status the status it answered with
     * @param mediaType the media type of its answer, if any
     */
    public UpstreamResponseException(URI uri, Response.StatusType status, MediaType mediaType)
    {
        super("<" + uri + "> answered " + status.getStatusCode() + " " + status.getReasonPhrase() + (mediaType != null ? " (" + mediaType + ")" : ""));
        this.uri = uri;
        this.status = status;
        this.mediaType = mediaType;
    }

    /**
     * Returns the endpoint URI.
     *
     * @return URI
     */
    public URI getURI()
    {
        return uri;
    }

    /**
     * Returns the status the endpoint answered with.
     *
     * @return status
     */
    public Response.StatusType getStatus()
    {
        return status;
    }

    /**
     * Returns the media type of the endpoint's answer.
     *
     * @return media type or null
     */
    public MediaType getMediaType()
    {
        return mediaType;
    }

}

/*
 * Copyright 2019 Martynas Jusevičius <martynas@atomgraph.com>.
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
package com.atomgraph.core.client;

import com.atomgraph.core.MediaTypes;
import com.atomgraph.core.exception.UpstreamNoResponseException;
import com.atomgraph.core.exception.UpstreamResponseException;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A common base class for all HTTP-based protocol clients.
 * Note that <code>Response</code> objects returned by methods of this class <em>are not</em> closed.
 * 
 * @author Martynas Jusevičius {@literal <martynas@atomgraph.com>}
 */
public abstract class ClientBase
{
    
    private static final Logger log = LoggerFactory.getLogger(ClientBase.class);

    private final MediaTypes mediaTypes;
    
    protected ClientBase(MediaTypes mediaTypes)
    {
        if (mediaTypes == null) throw new IllegalArgumentException("MediaTypes cannot be null");
        this.mediaTypes = mediaTypes;
    }
    
    public abstract MediaType getDefaultMediaType();
    
    public MediaType[] getReadableMediaTypes(Class clazz)
    {
        return getMediaTypes().getReadable(clazz).toArray(jakarta.ws.rs.core.MediaType[]::new);
    }
    
    /**
     * Passes a successful response through, and reports any other one.
     * The response that is not passed through is closed here, since the caller's try-with-resources might not have received it.
     *
     * @param uri the URI that is reported as having answered
     * @param cr client response
     * @return the same response, if its status is successful
     * @throws UpstreamResponseException if it is not
     */
    protected Response successful(URI uri, Response cr)
    {
        if (cr.getStatusInfo().getFamily() == Response.Status.Family.SUCCESSFUL) return cr;

        UpstreamResponseException ex = new UpstreamResponseException(uri, cr.getStatusInfo(), cr.getMediaType());
        cr.close();
        throw ex;
    }

    /**
     * Makes a request, and reports an I/O failure of it as the endpoint not having responded.
     * Any other failure of the JAX-RS client, such as an entity that has no provider, is left as it is.
     *
     * @param uri the URI that is reported as not having responded
     * @param request the request
     * @return the response
     * @throws UpstreamNoResponseException if no connection could be made, the response did not arrive in time, or the connection was lost
     */
    protected Response answered(URI uri, Supplier<Response> request)
    {
        try
        {
            return request.get();
        }
        catch (ProcessingException ex)
        {
            if (ex instanceof UpstreamNoResponseException || !UpstreamNoResponseException.isIOFailure(ex)) throw ex;

            throw new UpstreamNoResponseException(uri, ex);
        }
    }

    public MediaTypes getMediaTypes()
    {
        return mediaTypes;
    }
    
}

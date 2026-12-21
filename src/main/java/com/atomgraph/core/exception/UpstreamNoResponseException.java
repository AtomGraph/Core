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

import jakarta.ws.rs.ProcessingException;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.URI;

/**
 * A client request to an endpoint got no response: no connection could be made, the response did not arrive in time,
 * or the connection was lost.
 *
 * Thrown by the client in place of the <code>ProcessingException</code> the JAX-RS client reports an I/O failure
 * with, which it is a kind of, with the same message and the same cause: code that handles that one handles this one
 * unchanged. What it adds is that it can be told apart from the <code>ProcessingException</code>s a server's own
 * runtime throws, so that a server can map it to a response of its own, as it does
 * {@link UpstreamResponseException} when the endpoint did answer. Like that one, it says what happened and leaves
 * deciding what it means for the server's caller to the server.
 *
 * @author Martynas Jusevičius {@literal <martynas@atomgraph.com>}
 */
public class UpstreamNoResponseException extends ProcessingException
{

    private final URI uri;

    /**
     * Constructs exception.
     *
     * @param uri the endpoint URI
     * @param ex the I/O failure, as the JAX-RS client reported it
     */
    public UpstreamNoResponseException(URI uri, ProcessingException ex)
    {
        super(ex.getMessage(), ex.getCause());
        this.uri = uri;
        setStackTrace(ex.getStackTrace());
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
     * Tells whether the endpoint had the request and its response did not arrive in time, as opposed to a connection
     * that could not be made or was lost.
     *
     * @return true if reading the response timed out
     */
    public boolean isTimeout()
    {
        return getCause() instanceof SocketTimeoutException;
    }

    /**
     * Tells whether an exception of the JAX-RS client is an I/O failure, as opposed to one of its own processing,
     * such as an entity that has no provider.
     *
     * @param ex the client's exception
     * @return true if it was caused by an I/O failure
     */
    public static boolean isIOFailure(ProcessingException ex)
    {
        return ex.getCause() instanceof IOException;
    }

}

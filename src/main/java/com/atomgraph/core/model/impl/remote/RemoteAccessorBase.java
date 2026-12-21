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
package com.atomgraph.core.model.impl.remote;

import com.atomgraph.core.exception.BadGatewayException;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.ServerErrorException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import java.net.SocketTimeoutException;

/**
 * A common base class for accessors of remote endpoints, which decide what the endpoint's failures mean for this
 * server's response.
 *
 * @author Martynas Jusevičius {@literal <martynas@atomgraph.com>}
 */
public abstract class RemoteAccessorBase
{

    /**
     * Decides what a failed request to the endpoint means for this server's response.
     * The endpoint is behind this one, so its failures are this gateway's: an answer that did not arrive in time is
     * <code>504 Gateway Timeout</code>, any other failure <code>502 Bad Gateway</code>. The endpoint's own status is
     * not passed through - it describes the endpoint, not the request this server's caller made.
     * 
     * @param ex the failure: an unsuccessful answer, or a request that got none
     * @return the exception to throw
     */
    protected WebApplicationException gatewayFailure(RuntimeException ex)
    {
        if (ex instanceof ProcessingException && ex.getCause() instanceof SocketTimeoutException)
            return new ServerErrorException(Response.Status.GATEWAY_TIMEOUT, ex);
        
        return new BadGatewayException(ex);
    }

}

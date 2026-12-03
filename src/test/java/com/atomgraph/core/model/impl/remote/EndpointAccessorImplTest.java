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

import com.atomgraph.core.MediaTypes;
import com.atomgraph.core.client.SPARQLClient;
import com.atomgraph.core.exception.BadGatewayException;
import com.atomgraph.core.exception.UpstreamResponseException;
import com.atomgraph.core.io.ModelProvider;
import com.atomgraph.core.io.ResultSetProvider;
import com.atomgraph.core.mapper.BadGatewayExceptionMapper;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.ClientRequestFilter;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.util.List;
import org.apache.jena.query.Query;
import org.apache.jena.query.QueryFactory;
import org.apache.jena.update.UpdateFactory;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

/**
 * What the remote endpoint accessor answers when the endpoint behind it fails.
 *
 * The endpoint is the accessor's upstream, so a failure there is a gateway failure here: an unsuccessful answer is
 * <code>502 Bad Gateway</code>, no answer in time <code>504 Gateway Timeout</code>. Before, an error page was read as
 * a query result, and the missing reader for its media type surfaced as a <code>500</code>; an update the endpoint
 * refused was reported as applied. The endpoint never leaves the process - a filter answers in its place.
 *
 * @author Martynas Jusevičius {@literal <martynas@atomgraph.com>}
 */
public class EndpointAccessorImplTest
{

    public static final String ENDPOINT_URI = "http://localhost/sparql";
    public static final String ERROR_PAGE = "<!DOCTYPE html><html><body><h1>503 Backend fetch failed</h1></body></html>";

    private static final Query SELECT = QueryFactory.create("SELECT * WHERE { ?s ?p ?o }");
    private static final Query CONSTRUCT = QueryFactory.create("CONSTRUCT WHERE { ?s ?p ?o }");
    private static final Query ASK = QueryFactory.create("ASK { ?s ?p ?o }");

    /** An endpoint whose every answer is the given status and HTML page, the way Varnish answers a timed-out backend. */
    private static SPARQLClient answering(Response.Status status)
    {
        return endpoint(request -> request.abortWith(Response.status(status).type(MediaType.TEXT_HTML_TYPE.withCharset("utf-8")).entity(ERROR_PAGE).build()));
    }

    private static SPARQLClient endpoint(ClientRequestFilter filter)
    {
        Client client = ClientBuilder.newClient().register(new ModelProvider()).register(new ResultSetProvider());
        SPARQLClient sparqlClient = SPARQLClient.create(new MediaTypes(), client.target(ENDPOINT_URI));
        sparqlClient.register(filter);
        return sparqlClient;
    }

    private static EndpointAccessorImpl accessor(SPARQLClient sparqlClient)
    {
        return new EndpointAccessorImpl(sparqlClient);
    }

    /** The status the server answers with: a BadGatewayException carries 500 and gets its 502 from the mapper Core registers. */
    private static int status(WebApplicationException ex)
    {
        if (ex instanceof BadGatewayException badGatewayException) return new BadGatewayExceptionMapper().toResponse(badGatewayException).getStatus();
        
        return ex.getResponse().getStatus();
    }

    @Test
    public void testSelectAnsweredWithErrorPageIsBadGateway()
    {
        WebApplicationException ex = assertThrows(WebApplicationException.class,
            () -> accessor(answering(Response.Status.SERVICE_UNAVAILABLE)).select(SELECT, List.of(), List.of()));

        assertEquals(Response.Status.BAD_GATEWAY.getStatusCode(), status(ex));
        assertTrue(ex.getCause() instanceof UpstreamResponseException, "the endpoint's answer is not the cause");
        assertEquals(Response.Status.SERVICE_UNAVAILABLE.getStatusCode(), ((UpstreamResponseException)ex.getCause()).getStatus().getStatusCode());
    }

    @Test
    public void testConstructAnsweredWithErrorPageIsBadGateway()
    {
        WebApplicationException ex = assertThrows(WebApplicationException.class,
            () -> accessor(answering(Response.Status.INTERNAL_SERVER_ERROR)).loadModel(CONSTRUCT, List.of(), List.of()));

        assertEquals(Response.Status.BAD_GATEWAY.getStatusCode(), status(ex));
    }

    @Test
    public void testAskAnsweredWithErrorPageIsBadGateway()
    {
        WebApplicationException ex = assertThrows(WebApplicationException.class,
            () -> accessor(answering(Response.Status.SERVICE_UNAVAILABLE)).ask(ASK, List.of(), List.of()));

        assertEquals(Response.Status.BAD_GATEWAY.getStatusCode(), status(ex));
    }

    /** The endpoint rejecting a query is still the gateway's failure: its 400 is about the request this server made. */
    @Test
    public void testSelectRejectedByEndpointIsBadGateway()
    {
        WebApplicationException ex = assertThrows(WebApplicationException.class,
            () -> accessor(answering(Response.Status.BAD_REQUEST)).select(SELECT, List.of(), List.of()));

        assertEquals(Response.Status.BAD_GATEWAY.getStatusCode(), status(ex));
    }

    /** An update the endpoint refused was reported as applied. */
    @Test
    public void testUpdateRefusedByEndpointIsBadGateway()
    {
        WebApplicationException ex = assertThrows(WebApplicationException.class,
            () -> accessor(answering(Response.Status.BAD_REQUEST)).update(UpdateFactory.create("CLEAR DEFAULT"), List.of(), List.of()));

        assertEquals(Response.Status.BAD_GATEWAY.getStatusCode(), status(ex));
    }

    @Test
    public void testSelectWithoutAnswerInTimeIsGatewayTimeout()
    {
        SPARQLClient timingOut = endpoint(request -> { throw new SocketTimeoutException("Read timed out"); });

        WebApplicationException ex = assertThrows(WebApplicationException.class,
            () -> accessor(timingOut).select(SELECT, List.of(), List.of()));

        assertEquals(Response.Status.GATEWAY_TIMEOUT.getStatusCode(), status(ex));
    }

    /** The client reports the endpoint's answer, and does not decide a server response from it. */
    @Test
    public void testClientReportsUnsuccessfulAnswer()
    {
        UpstreamResponseException ex = assertThrows(UpstreamResponseException.class,
            () -> answering(Response.Status.SERVICE_UNAVAILABLE).select(SELECT));

        assertEquals(Response.Status.SERVICE_UNAVAILABLE.getStatusCode(), ex.getStatus().getStatusCode());
        assertEquals(URI.create(ENDPOINT_URI), ex.getURI());
        assertTrue(ex.getMediaType().isCompatible(MediaType.TEXT_HTML_TYPE), "the answer's media type is not reported");
    }

    @Test
    public void testClientRefusedUpdateIsReported()
    {
        assertThrows(UpstreamResponseException.class,
            () -> answering(Response.Status.BAD_REQUEST).update(UpdateFactory.create("CLEAR DEFAULT"), null));
    }

}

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
import com.atomgraph.core.client.GraphStoreClient;
import com.atomgraph.core.client.QuadStoreClient;
import com.atomgraph.core.exception.BadGatewayException;
import com.atomgraph.core.exception.UpstreamResponseException;
import com.atomgraph.core.io.DatasetProvider;
import com.atomgraph.core.io.ModelProvider;
import com.atomgraph.core.mapper.BadGatewayExceptionMapper;
import com.atomgraph.core.model.DatasetAccessor;
import com.atomgraph.core.model.DatasetQuadAccessor;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.ClientRequestFilter;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.jena.query.Dataset;
import org.apache.jena.query.DatasetFactory;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * What the remote graph and quad store accessors answer when the store behind them fails: as
 * {@link EndpointAccessorImpl}, <code>502 Bad Gateway</code> for an unsuccessful answer and
 * <code>504 Gateway Timeout</code> for none in time.
 *
 * @author Martynas Jusevičius {@literal <martynas@atomgraph.com>}
 */
public class StoreAccessorImplTest
{

    public static final URI STORE_URI = URI.create("http://localhost/service");
    public static final String GRAPH_URI = "http://named/graph";

    private static ClientRequestFilter answering(Response.Status status)
    {
        return request -> request.abortWith(Response.status(status).type(MediaType.TEXT_HTML_TYPE).entity("<html><body>Error</body></html>").build());
    }

    private static Client client(ClientRequestFilter filter)
    {
        return ClientBuilder.newClient().register(new ModelProvider()).register(new DatasetProvider()).register(filter);
    }

    private static DatasetAccessor graphAccessor(ClientRequestFilter filter)
    {
        return new DatasetAccessorImpl(GraphStoreClient.create(client(filter), new MediaTypes(), STORE_URI));
    }

    private static Map<String, Executable> operations(ClientRequestFilter filter)
    {
        Model model = ModelFactory.createDefaultModel();
        Dataset dataset = DatasetFactory.create();
        DatasetAccessor graphs = graphAccessor(filter);
        DatasetQuadAccessor quads = new DatasetQuadAccessorImpl(QuadStoreClient.create(new MediaTypes(), client(filter).target(STORE_URI)));

        Map<String, Executable> operations = new LinkedHashMap<>();
        operations.put("graph getModel()", graphs::getModel);
        operations.put("graph getModel(uri)", () -> graphs.getModel(GRAPH_URI));
        operations.put("graph containsModel(uri)", () -> graphs.containsModel(GRAPH_URI));
        operations.put("graph add()", () -> graphs.add(model));
        operations.put("graph add(uri)", () -> graphs.add(GRAPH_URI, model));
        operations.put("graph putModel()", () -> graphs.putModel(model));
        operations.put("graph putModel(uri)", () -> graphs.putModel(GRAPH_URI, model));
        operations.put("graph deleteDefault()", graphs::deleteDefault);
        operations.put("graph deleteModel(uri)", () -> graphs.deleteModel(GRAPH_URI));
        operations.put("quad get()", quads::get);
        operations.put("quad add()", () -> quads.add(dataset));
        operations.put("quad replace()", () -> quads.replace(dataset));
        operations.put("quad delete()", quads::delete);
        operations.put("quad patch()", () -> quads.patch(dataset));
        return operations;
    }

    /** The status the server answers with: a BadGatewayException carries 500 and gets its 502 from the mapper Core registers. */
    private static int status(WebApplicationException ex)
    {
        if (ex instanceof BadGatewayException badGatewayException) return new BadGatewayExceptionMapper().toResponse(badGatewayException).getStatus();

        return ex.getResponse().getStatus();
    }

    @Test
    public void testUnsuccessfulAnswerIsBadGateway()
    {
        operations(answering(Response.Status.SERVICE_UNAVAILABLE)).forEach((name, operation) ->
        {
            WebApplicationException ex = assertThrows(WebApplicationException.class, operation, name);

            assertEquals(Response.Status.BAD_GATEWAY.getStatusCode(), status(ex), name);
            assertTrue(ex.getCause() instanceof UpstreamResponseException, name + ": the store's answer is not the cause");
        });
    }

    @Test
    public void testNoAnswerInTimeIsGatewayTimeout()
    {
        operations(request -> { throw new SocketTimeoutException("Read timed out"); }).forEach((name, operation) ->
        {
            WebApplicationException ex = assertThrows(WebApplicationException.class, operation, name);

            assertEquals(Response.Status.GATEWAY_TIMEOUT.getStatusCode(), status(ex), name);
        });
    }

    @Test
    public void testMissingNamedGraphIsNotFound()
    {
        DatasetAccessor graphs = graphAccessor(answering(Response.Status.NOT_FOUND));

        assertThrows(NotFoundException.class, () -> graphs.getModel(GRAPH_URI));
        assertThrows(NotFoundException.class, () -> graphs.deleteModel(GRAPH_URI));
    }

}

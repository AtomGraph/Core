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
package com.atomgraph.core.client;

import com.atomgraph.core.MediaTypes;
import com.atomgraph.core.exception.UpstreamNoResponseException;
import com.atomgraph.core.io.DatasetProvider;
import com.atomgraph.core.io.ModelProvider;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.ClientRequestFilter;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import org.apache.jena.query.Dataset;
import org.apache.jena.query.DatasetFactory;
import org.apache.jena.query.QueryFactory;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.sparql.vocabulary.FOAF;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the store clients report when a request gets no response from the store.
 *
 * The store never leaves the process: a filter fails in its place with the I/O failure a connector would run into,
 * which the JAX-RS client reports as a <code>ProcessingException</code> caused by it, as it does a connector's.
 *
 * @author Martynas Jusevičius {@literal <martynas@atomgraph.com>}
 */
public class StoreClientNoResponseTest
{

    public static final URI STORE_URI = URI.create("http://localhost/service");
    public static final String GRAPH_URI = "http://named/graph";

    private static Client failing(Supplier<? extends Exception> failure)
    {
        return ClientBuilder.newClient().
            register(new ModelProvider()).
            register(new DatasetProvider()).
            register((ClientRequestFilter)request ->
            {
                Exception ex = failure.get();
                if (ex instanceof IOException io) throw io;
                throw (RuntimeException)ex;
            });
    }

    private static Model model()
    {
        return ModelFactory.createDefaultModel().
            add(ResourceFactory.createResource("http://named/graph/resource"), FOAF.name, "Smth");
    }

    private static Map<String, Executable> operations(Client client)
    {
        GraphStoreClient gsc = GraphStoreClient.create(client, new MediaTypes(), STORE_URI);
        QuadStoreClient qsc = QuadStoreClient.create(new MediaTypes(), client.target(STORE_URI));
        SPARQLClient sc = SPARQLClient.create(new MediaTypes(), client.target(STORE_URI));
        Dataset dataset = DatasetFactory.create(model());

        Map<String, Executable> operations = new LinkedHashMap<>();
        operations.put("graph store getModel(uri)", () -> gsc.getModel(GRAPH_URI));
        operations.put("graph store containsModel(uri)", () -> gsc.containsModel(GRAPH_URI));
        operations.put("graph store add(uri)", () -> gsc.add(GRAPH_URI, model()));
        operations.put("graph store putModel(uri)", () -> gsc.putModel(GRAPH_URI, model()));
        operations.put("graph store deleteModel(uri)", () -> gsc.deleteModel(GRAPH_URI));
        operations.put("graph store getModel()", gsc::getModel);
        operations.put("graph store putModel()", () -> gsc.putModel(model()));
        operations.put("quad store get()", qsc::get);
        operations.put("quad store add()", () -> qsc.add(dataset));
        operations.put("quad store replace()", () -> qsc.replace(dataset));
        operations.put("quad store delete()", qsc::delete);
        operations.put("quad store patch()", () -> qsc.patch(dataset));
        operations.put("SPARQL query", () -> sc.loadModel(QueryFactory.create("DESCRIBE <" + GRAPH_URI + ">")));
        return operations;
    }

    private static void assertNoResponse(Supplier<? extends IOException> failure, boolean timeout)
    {
        operations(failing(failure)).forEach((name, operation) ->
        {
            UpstreamNoResponseException ex = assertThrows(UpstreamNoResponseException.class, operation, name);

            assertEquals(failure.get().getClass(), ex.getCause().getClass(), name + " does not keep the failure as its cause");
            assertEquals(STORE_URI, ex.getURI(), name);
            assertEquals(timeout, ex.isTimeout(), name);
        });
    }

    @Test
    public void testRefusedConnectionIsNoResponse()
    {
        assertNoResponse(() -> new ConnectException("Connection refused"), false);
    }

    @Test
    public void testUnknownHostIsNoResponse()
    {
        assertNoResponse(() -> new UnknownHostException("store.invalid"), false);
    }

    @Test
    public void testReadTimeoutIsNoResponseInTime()
    {
        assertNoResponse(() -> new SocketTimeoutException("Read timed out"), true);
    }

    /** Without an endpoint it is the graph that has not responded. */
    @Test
    public void testDirectGraphStoreClientReportsGraphURI()
    {
        GraphStoreClient gsc = GraphStoreClient.create(failing(() -> new ConnectException("Connection refused")), new MediaTypes());

        assertEquals(URI.create(GRAPH_URI), assertThrows(UpstreamNoResponseException.class, () -> gsc.getModel(GRAPH_URI)).getURI());
    }

    /** It is the same failure to code that knows the JAX-RS client's exception only: message, cause and all. */
    @Test
    public void testNoResponseReadsAsTheClientsException()
    {
        GraphStoreClient gsc = GraphStoreClient.create(failing(() -> new SocketTimeoutException("Read timed out")), new MediaTypes(), STORE_URI);

        ProcessingException ex = assertThrows(ProcessingException.class, () -> gsc.putModel(GRAPH_URI, model()));
        assertTrue(ex.getCause() instanceof SocketTimeoutException);
        assertTrue(ex.getMessage().contains("Read timed out"));
    }

    /** A failure of the client's own processing is not the store's silence. */
    @Test
    public void testOtherClientFailureIsLeftAsItIs()
    {
        ProcessingException own = new ProcessingException("No provider");

        operations(failing(() -> own)).forEach((name, operation) ->
        {
            ProcessingException ex = assertThrows(ProcessingException.class, operation, name);

            assertFalse(ex instanceof UpstreamNoResponseException, name);
            assertSame(own, ex, name);
        });
    }

}

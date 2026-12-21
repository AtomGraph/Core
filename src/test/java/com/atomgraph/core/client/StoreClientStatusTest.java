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
import com.atomgraph.core.exception.UpstreamResponseException;
import com.atomgraph.core.io.DatasetProvider;
import com.atomgraph.core.io.ModelProvider;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.jena.query.Dataset;
import org.apache.jena.query.DatasetFactory;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.sparql.vocabulary.FOAF;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * What the Graph Store and Quad Store clients report when the store does not answer with success.
 *
 * Before, a write the store refused was reported as done, and an error page was read as RDF. The store never leaves
 * the process - a filter answers in its place.
 *
 * @author Martynas Jusevičius {@literal <martynas@atomgraph.com>}
 */
public class StoreClientStatusTest
{

    public static final URI STORE_URI = URI.create("http://localhost/service");
    public static final String GRAPH_URI = "http://named/graph";
    public static final String ERROR_PAGE = "<!DOCTYPE html><html><body><h1>Backend fetch failed</h1></body></html>";

    private static Client answering(int status)
    {
        return ClientBuilder.newClient().
            register(new ModelProvider()).
            register(new DatasetProvider()).
            register((jakarta.ws.rs.client.ClientRequestFilter)request ->
                request.abortWith(status == Response.Status.NO_CONTENT.getStatusCode() ?
                    Response.noContent().build() :
                    Response.status(status).type(MediaType.TEXT_HTML_TYPE.withCharset("utf-8")).entity(ERROR_PAGE).build()));
    }

    private static GraphStoreClient graphStore(int status)
    {
        return GraphStoreClient.create(answering(status), new MediaTypes(), STORE_URI);
    }

    private static GraphStoreClient directGraphStore(int status)
    {
        return GraphStoreClient.create(answering(status), new MediaTypes());
    }

    private static QuadStoreClient quadStore(int status)
    {
        return QuadStoreClient.create(new MediaTypes(), answering(status).target(STORE_URI));
    }

    private static Model model()
    {
        return ModelFactory.createDefaultModel().
            add(ResourceFactory.createResource("http://named/graph/resource"), FOAF.name, "Smth");
    }

    private static Map<String, Executable> namedGraphOperations(GraphStoreClient gsc)
    {
        Map<String, Executable> operations = new LinkedHashMap<>();
        operations.put("getModel(uri)", () -> gsc.getModel(GRAPH_URI));
        operations.put("add(uri)", () -> gsc.add(GRAPH_URI, model()));
        operations.put("putModel(uri)", () -> gsc.putModel(GRAPH_URI, model()));
        operations.put("deleteModel(uri)", () -> gsc.deleteModel(GRAPH_URI));
        return operations;
    }

    private static Map<String, Executable> defaultGraphOperations(GraphStoreClient gsc)
    {
        Map<String, Executable> operations = new LinkedHashMap<>();
        operations.put("getModel()", gsc::getModel);
        operations.put("add()", () -> gsc.add(model()));
        operations.put("putModel()", () -> gsc.putModel(model()));
        operations.put("deleteDefault()", gsc::deleteDefault);
        return operations;
    }

    private static Map<String, Executable> quadOperations(QuadStoreClient qsc)
    {
        Dataset dataset = DatasetFactory.create(model());
        Map<String, Executable> operations = new LinkedHashMap<>();
        operations.put("get()", qsc::get);
        operations.put("add()", () -> qsc.add(dataset));
        operations.put("replace()", () -> qsc.replace(dataset));
        operations.put("delete()", qsc::delete);
        operations.put("patch()", () -> qsc.patch(dataset));
        return operations;
    }

    private static void assertReported(Map<String, Executable> operations, int status, URI uri)
    {
        operations.forEach((name, operation) ->
        {
            UpstreamResponseException ex = assertThrows(UpstreamResponseException.class, operation, name + " answered with " + status);

            assertEquals(status, ex.getStatus().getStatusCode(), name);
            assertEquals(uri, ex.getURI(), name);
            assertTrue(MediaType.TEXT_HTML_TYPE.isCompatible(ex.getMediaType()), name + " does not report the answer's media type");
        });
    }

    @Test
    public void testGraphStoreClientReportsUnsuccessfulAnswer()
    {
        for (int status : new int[]{ 303, 400, 403, 429, 500, 503 })
        {
            assertReported(namedGraphOperations(graphStore(status)), status, STORE_URI);
            assertReported(defaultGraphOperations(graphStore(status)), status, STORE_URI);
        }
    }

    /** Without an endpoint it is the graph that has answered. */
    @Test
    public void testDirectGraphStoreClientReportsGraphURI()
    {
        assertReported(namedGraphOperations(directGraphStore(500)), 500, URI.create(GRAPH_URI));
    }

    @Test
    public void testQuadStoreClientReportsUnsuccessfulAnswer()
    {
        for (int status : new int[]{ 303, 400, 403, 404, 429, 500, 503 })
            assertReported(quadOperations(quadStore(status)), status, STORE_URI);
    }

    @Test
    public void testMissingNamedGraphIsNotFound()
    {
        GraphStoreClient gsc = graphStore(404);

        assertThrows(NotFoundException.class, () -> gsc.getModel(GRAPH_URI));
        assertThrows(NotFoundException.class, () -> gsc.add(GRAPH_URI, model()));
        assertThrows(NotFoundException.class, () -> gsc.deleteModel(GRAPH_URI));
        assertFalse(gsc.containsModel(GRAPH_URI));
    }

    /** PUT creates a missing graph and the default graph always exists, so what is not found there is the store. */
    @Test
    public void testNotFoundWithoutMissingGraphIsReported()
    {
        assertReported(Map.of("putModel(uri)", () -> graphStore(404).putModel(GRAPH_URI, model())), 404, STORE_URI);
        assertReported(defaultGraphOperations(graphStore(404)), 404, STORE_URI);
    }

    /** A store that failed has not said that the graph is absent. */
    @Test
    public void testContainsModelReportsServerErrorOnly()
    {
        assertReported(Map.of("containsModel()", () -> graphStore(503).containsModel(GRAPH_URI)), 503, STORE_URI);
        assertFalse(graphStore(405).containsModel(GRAPH_URI));
        assertTrue(graphStore(200).containsModel(GRAPH_URI));
    }

    @Test
    public void testSuccessfulWritesPass()
    {
        GraphStoreClient gsc = graphStore(204);
        QuadStoreClient qsc = quadStore(204);

        gsc.add(GRAPH_URI, model());
        gsc.putModel(GRAPH_URI, model());
        gsc.deleteModel(GRAPH_URI);
        gsc.add(model());
        gsc.putModel(model());
        gsc.deleteDefault();
        qsc.add(DatasetFactory.create(model()));
        qsc.replace(DatasetFactory.create(model()));
        qsc.delete();
        qsc.patch(DatasetFactory.create(model()));
    }

    /** The methods that return the response leave its status to the caller. */
    @Test
    public void testRawResponseIsNotChecked()
    {
        try (Response cr = graphStore(503).get(URI.create(GRAPH_URI)))
        {
            assertEquals(503, cr.getStatus());
        }
        try (Response cr = quadStore(503).delete(new MediaType[]{}))
        {
            assertEquals(503, cr.getStatus());
        }
    }

}

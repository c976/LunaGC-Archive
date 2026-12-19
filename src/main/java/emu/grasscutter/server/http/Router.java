package emu.grasscutter.server.http;

import io.javalin.config.RoutesConfig;
import io.javalin.http.Handler;

/** Defines routes for a Javalin {@link RoutesConfig} instance. */
public interface Router {

    /**
     * Called when the router is initialized by the HTTP server.
     *
     * @param routes A Javalin routes configuration.
     */
    void applyRoutes(RoutesConfig routes);

    /**
     * Applies this handler to all endpoint types
     *
     * @param routes A Javalin routes configuration.
     * @param path
     * @param ctx
     * @return The Javalin routes configuration.
     */
    default RoutesConfig allRoutes(RoutesConfig routes, String path, Handler ctx) {
        routes.get(path, ctx);
        routes.post(path, ctx);
        routes.put(path, ctx);
        routes.patch(path, ctx);
        routes.delete(path, ctx);

        return routes;
    }
}

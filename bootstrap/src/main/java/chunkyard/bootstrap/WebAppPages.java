package chunkyard.bootstrap;

import jakarta.enterprise.event.Observes;

import io.vertx.core.http.HttpMethod;
import io.vertx.ext.web.Router;

/** Pages such as /friends exist only inside the web app, so opening or reloading one has to load the app. */
class WebAppPages {

    /** Everything without a file extension, except the addresses the backend answers itself. */
    private static final String PAGE = "/(?!(?:api|q|login)(?:/|$))[^.]*";

    void install(@Observes Router router) {
        router.routeWithRegex(PAGE)
                .method(HttpMethod.GET)
                .method(HttpMethod.HEAD)
                .order(-1)
                .handler(page -> page.reroute(page.request().method(), "/index.html"));
    }
}

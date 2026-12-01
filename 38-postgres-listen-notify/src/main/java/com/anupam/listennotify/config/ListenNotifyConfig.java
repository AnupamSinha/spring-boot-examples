package com.anupam.listennotify.config;

import com.anupam.listennotify.listen.Backoff;
import com.anupam.listennotify.listen.ListenerLifecycle;
import com.anupam.listennotify.listen.ListenerLoop;
import com.anupam.listennotify.listen.NotificationDispatcher;
import com.anupam.listennotify.listen.PgNotificationSource;
import com.anupam.listennotify.listen.Sleeper;
import com.anupam.listennotify.store.JdbcNotificationStore;
import com.anupam.listennotify.store.NotificationStore;
import com.anupam.listennotify.web.SseHub;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Wires the store, the dispatcher and the listener. The store uses the pooled data source; the
 * listener opens its own connection from the same URL and credentials.
 *
 * @author Anupam
 */
@Configuration
@EnableConfigurationProperties(ListenProperties.class)
public class ListenNotifyConfig {

    /**
     * Store on the pooled data source.
     *
     * @param jdbc JDBC client
     * @return the store
     */
    @Bean
    public NotificationStore notificationStore(JdbcClient jdbc) {
        return new JdbcNotificationStore(jdbc);
    }

    /**
     * Dispatcher that fans delivered rows out to SSE subscribers.
     *
     * @param store row store
     * @param hub   SSE hub
     * @param props listener settings
     * @return the dispatcher
     */
    @Bean
    public NotificationDispatcher notificationDispatcher(NotificationStore store, SseHub hub,
                                                         ListenProperties props) {
        return new NotificationDispatcher(store, hub::broadcast, props.recentCapacity(), 100);
    }

    /**
     * The listener lifecycle, created only when {@code listen.enabled} is true (default).
     *
     * @param dispatcher dispatcher
     * @param ds         datasource settings (URL and credentials) for the dedicated connection
     * @param props      listener settings
     * @return the lifecycle bean
     */
    @Bean
    @ConditionalOnProperty(prefix = "listen", name = "enabled", havingValue = "true", matchIfMissing = true)
    public ListenerLifecycle listenerLifecycle(NotificationDispatcher dispatcher, DataSourceProperties ds,
                                               ListenProperties props) {
        ListenerLoop loop = new ListenerLoop(
                () -> new PgNotificationSource(ds.determineUrl(), ds.determineUsername(),
                        ds.determinePassword(), props.channel()),
                dispatcher,
                new Backoff(props.backoffInitial(), props.backoffMax()),
                Sleeper.SYSTEM,
                props.pollTimeout());
        return new ListenerLifecycle(loop);
    }
}

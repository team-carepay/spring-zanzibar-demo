package com.carepay.demo.configuration;

import com.carepay.demo.security.HibernateEncryptionListener;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManagerFactory;
import lombok.RequiredArgsConstructor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.internal.SessionFactoryImpl;
import org.springframework.context.annotation.Configuration;

@Configuration
@RequiredArgsConstructor
public class HibernateConfiguration {

    private final EntityManagerFactory entityManagerFactory;
    private final HibernateEncryptionListener encryptionListener;

    @PostConstruct
    void registerEventListeners() {
        final SessionFactoryImpl sessionFactory = entityManagerFactory.unwrap(SessionFactoryImpl.class);
        final EventListenerRegistry eventListenerRegistry = sessionFactory.getServiceRegistry().getService(EventListenerRegistry.class);
        eventListenerRegistry.appendListeners(EventType.PRE_LOAD, encryptionListener);
        eventListenerRegistry.appendListeners(EventType.PRE_INSERT, encryptionListener);
        eventListenerRegistry.appendListeners(EventType.PRE_UPDATE, encryptionListener);
    }
}

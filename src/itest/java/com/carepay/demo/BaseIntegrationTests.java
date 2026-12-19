package com.carepay.demo;

import com.carepay.demo.security.SpiceDBClient;
import org.springframework.boot.graphql.test.autoconfigure.tester.AutoConfigureGraphQlTester;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Base class of every integration test. All of them share this one Spring context, so subclasses must not add anything
 * that changes the context configuration: no {@code @TestPropertySource}, {@code @MockitoBean}, {@code @Import},
 * {@code @AutoConfigure...}, {@code @DirtiesContext}, other profiles... Put such configuration here, or in
 * application-itest.yml, for all of them.
 */
@SpringBootTest
@ActiveProfiles("itest") // application-itest.yml: Docker Compose support
@AutoConfigureMockMvc
@AutoConfigureGraphQlTester // in-process: a mock user does not travel over HTTP
public abstract class BaseIntegrationTests {

    /**
     * The real SpiceDB client, spied so that a test can stub fine-grained permission outcomes (with
     * {@code doReturn(..).when(spiceDb)}: {@code when(spiceDb.x())} would call the real method). Calls that are not
     * stubbed reach the real SpiceDB, e.g. the relationships of the data seeded by the Initializer.
     */
    @MockitoSpyBean
    protected SpiceDBClient spiceDb;
}

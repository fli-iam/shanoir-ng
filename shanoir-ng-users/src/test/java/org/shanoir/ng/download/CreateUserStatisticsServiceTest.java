/**
 * Shanoir NG - Import, manage and share neuroimaging data
 * Copyright (C) 2009-2019 Inria - https://www.inria.fr/
 * Contact us on https://project.inria.fr/shanoir/
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see https://www.gnu.org/licenses/gpl-3.0.html
 */

package org.shanoir.ng.download;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.shanoir.ng.shared.event.ShanoirEvent;
import org.shanoir.ng.shared.event.ShanoirEventService;
import org.shanoir.ng.shared.event.ShanoirEventType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.StoredProcedureQuery;

@ExtendWith(MockitoExtension.class)
public class CreateUserStatisticsServiceTest {

    private static final Long USER_ID = 42L;

    @Mock
    private EntityManager entityManager;

    @Mock
    private StoredProcedureQuery query;

    @Mock
    private ShanoirEventService eventService;

    @InjectMocks
    private CreateUserStatisticsService service;

    /** State of the event each time it is published (the service reuses the same instance). */
    private final List<PublishedEvent> published = new ArrayList<>();

    private record PublishedEvent(ShanoirEvent event, String eventType, Long userId, int status, Float progress, String message) { }

    @BeforeEach
    public void setUp() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("userId", USER_ID)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));

        given(entityManager.createStoredProcedureQuery("getUserStatistics")).willReturn(query);
        doAnswer(invocation -> {
            ShanoirEvent e = invocation.getArgument(0);
            published.add(new PublishedEvent(e, e.getEventType(), e.getUserId(), e.getStatus(), e.getProgress(), e.getMessage()));
            return null;
        }).when(eventService).publishEvent(any(ShanoirEvent.class));
    }

    @AfterEach
    public void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    public void downloadUserStatisticsWritesCsvInZip() throws IOException {
        List<Object[]> rows = List.of(
                new Object[] {"user_id", "username", "role", "study_name", "study_user_right"},
                new Object[] {1L, "jdoe", "Expert", "My, \"quoted\" study", "CAN_IMPORT"},
                new Object[] {2L, "nostudy", "User", null, null},
                new Object[] {3L, "multi", "User", "line1\nline2", "CAN_DOWNLOAD"});
        given(query.getResultList()).willReturn(rows);
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.downloadUserStatistics(response);

        assertEquals("application/zip", response.getContentType());
        assertEquals("attachment;filename=\"UserStatistics.zip\"", response.getHeader("Content-Disposition"));

        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            ZipEntry entry = zis.getNextEntry();
            assertEquals("UserStatistics.csv", entry.getName());
            String csv = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(
                    "user_id,username,role,study_name,study_user_right\n"
                    + "1,jdoe,Expert,\"My, \"\"quoted\"\" study\",CAN_IMPORT\n"
                    + "2,nostudy,User,,\n"
                    + "3,multi,User,\"line1\nline2\",CAN_DOWNLOAD\n",
                    csv);
            assertNull(zis.getNextEntry());
        }

        assertEquals(2, published.size());
        assertSame(published.get(0).event(), published.get(1).event());
        PublishedEvent start = published.get(0);
        assertEquals(ShanoirEventType.DOWNLOAD_USER_STATISTICS_EVENT, start.eventType());
        assertEquals(USER_ID, start.userId());
        assertEquals(ShanoirEvent.IN_PROGRESS, start.status());
        PublishedEvent end = published.get(1);
        assertEquals(ShanoirEvent.SUCCESS, end.status());
        assertEquals(1f, end.progress());
    }

    @Test
    public void downloadUserStatisticsPublishesErrorEventOnFailure() {
        PersistenceException failure = new PersistenceException("procedure failed");
        given(query.getResultList()).willThrow(failure);
        MockHttpServletResponse response = new MockHttpServletResponse();

        PersistenceException thrown = assertThrows(PersistenceException.class,
                () -> service.downloadUserStatistics(response));
        assertSame(failure, thrown);

        assertEquals(2, published.size());
        assertEquals(ShanoirEvent.IN_PROGRESS, published.get(0).status());
        PublishedEvent end = published.get(1);
        assertEquals(ShanoirEvent.ERROR, end.status());
        assertEquals(-1f, end.progress());
    }
}

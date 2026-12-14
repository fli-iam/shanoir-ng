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

package org.shanoir.ng.examination.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import java.io.IOException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.shanoir.ng.shared.event.ShanoirEvent;
import org.shanoir.ng.shared.event.ShanoirEventService;
import org.shanoir.ng.shared.event.ShanoirEventType;
import org.shanoir.ng.shared.exception.ShanoirException;
import org.shanoir.ng.storage.StorageService;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import tools.jackson.databind.ObjectMapper;

/**
 * What the job of a failed examination deletion tells its reader.
 */
@ExtendWith(MockitoExtension.class)
class ExaminationServiceImplDeleteAsyncTest {

    @InjectMocks
    private ExaminationServiceImpl service;

    /** the service calls itself through its proxy, so that deleteById runs in a transaction */
    @Mock
    private ExaminationService examinationService;

    @Mock
    private StorageService storageService;

    @Mock
    private ShanoirEventService eventService;

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Mock
    private ObjectMapper objectMapper;

    private ShanoirEvent newEvent() {
        return new ShanoirEvent(ShanoirEventType.DELETE_EXAMINATION_EVENT, "7", 1L,
                "Starting deletion of examination with id : 7", ShanoirEvent.IN_PROGRESS, 0, 5L);
    }

    private ShanoirEvent publishedEvent() {
        ArgumentCaptor<ShanoirEvent> captor = ArgumentCaptor.forClass(ShanoirEvent.class);
        verify(eventService).publishEvent(captor.capture());
        return captor.getValue();
    }

    @Test
    void failedDeletionPutsItsCauseInTheEventReport() throws Exception {
        // Until now the job only said "Error during deletion of examination with id : 7": the reason
        // was in the log of the datasets service, and only there.
        ShanoirEvent event = newEvent();
        doThrow(new ShanoirException("500: Could not reject instance from PACS: Internal Server Error for rejectURL: "
                + "http://pacs/studies/1.2.3/reject/113001%5EDCM - response: {\"errorMessage\":\"Pipe closed\"}"))
                .when(examinationService).deleteById(7L, event);

        service.deleteExaminationAsync(7L, 5L, event);

        ShanoirEvent published = publishedEvent();
        assertEquals(ShanoirEvent.ERROR, published.getStatus());
        assertEquals("Error during deletion of examination with id : 7", published.getMessage());
        assertTrue(published.getReport().contains("Could not reject instance from PACS"), published.getReport());
        assertTrue(published.getReport().contains("Pipe closed"), published.getReport());
    }

    @Test
    void failedDeletionReportsTheUnderlyingCauseToo() throws Exception {
        ShanoirEvent event = newEvent();
        doThrow(new ShanoirException("Could not reject instance from PACS: for rejectURL: http://pacs/studies/1.2.3/reject",
                new IOException("Read timed out"))).when(examinationService).deleteById(7L, event);

        service.deleteExaminationAsync(7L, 5L, event);

        String report = publishedEvent().getReport();
        assertTrue(report.contains("Could not reject instance from PACS"), report);
        assertTrue(report.contains("java.io.IOException: Read timed out"), report);
    }

    @Test
    void failedDeletionWithoutMessageStillNamesTheException() throws Exception {
        ShanoirEvent event = newEvent();
        doThrow(new IllegalStateException()).when(examinationService).deleteById(7L, event);

        service.deleteExaminationAsync(7L, 5L, event);

        assertEquals("java.lang.IllegalStateException", publishedEvent().getReport());
    }

    @Test
    void successfulDeletionLeavesTheReportEmpty() throws Exception {
        ShanoirEvent event = newEvent();

        service.deleteExaminationAsync(7L, 5L, event);

        assertNull(event.getReport());
        assertEquals(ShanoirEvent.IN_PROGRESS, event.getStatus());
    }
}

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

package org.shanoir.ng.dicom.web.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.ByteArrayEntity;
import org.dcm4che3.data.Attributes;
import org.dcm4che3.data.Tag;
import org.dcm4che3.data.UID;
import org.dcm4che3.data.VR;
import org.dcm4che3.io.DicomInputStream;
import org.dcm4che3.io.DicomOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.shanoir.ng.shared.exception.ShanoirException;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class DICOMWebServiceTest {

    private static final String SERVER_URL = "http://pacs/dicomweb/studies";

    /** a compressed frame, as the PACS answers it for a JPEG-LS serie */
    private static final String JLS_CONTENT_TYPE = "multipart/related;type=\"image/jls\";transfer-syntax="
            + UID.JPEGLSLossless;

    /** the Accept header OHIF sends: any transfer syntax its decoders can read */
    private static final String VIEWER_ACCEPT = "multipart/related;type=\"application/octet-stream\";transfer-syntax=*";

    private static final byte[] PIXEL_DATA = new byte[] {1, 2, 3, 4};

    private DICOMWebService dicomWebService;

    private CloseableHttpClient httpClient;

    @BeforeEach
    void setUp() {
        dicomWebService = new DICOMWebService();
        httpClient = mock(CloseableHttpClient.class);
        ReflectionTestUtils.setField(dicomWebService, "httpClient", httpClient);
        ReflectionTestUtils.setField(dicomWebService, "serverURL", SERVER_URL);
    }

    @Test
    void findInstanceReturnsNonEmptyDicomPart10() throws Exception {
        byte[] pacsDicom = createMinimalDicomPart10("Anonymous");
        mockPacsInstanceResponse(pacsDicom);

        ResponseEntity<?> response = dicomWebService.findInstance("1.2.3", "4.5.6", "7.8.9", null);

        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        byte[] body = getResponseBody(response);
        assertDicomPart10Preamble(body);
        assertEquals(pacsDicom.length, response.getHeaders().getContentLength());
    }

    @Test
    void findInstanceWithSubjectNameReturnsModifiedDicomPart10() throws Exception {
        byte[] pacsDicom = createMinimalDicomPart10("Anonymous");
        mockPacsInstanceResponse(pacsDicom);

        ResponseEntity<?> response = dicomWebService.findInstance("1.2.3", "4.5.6", "7.8.9", "Study Subject");

        assertNotNull(response);
        byte[] body = getResponseBody(response);
        assertDicomPart10Preamble(body);
        try (DicomInputStream dis = new DicomInputStream(new ByteArrayInputStream(body))) {
            Attributes attributes = dis.readDataset();
            assertEquals("Study Subject", attributes.getString(Tag.PatientName));
            assertEquals("Study Subject", attributes.getString(Tag.PatientID));
        }
    }

    @Test
    void findInstanceForwardsPacsErrorStatusInsteadOfAnEmptyOk() throws Exception {
        CloseableHttpResponse httpResponse = mock(CloseableHttpResponse.class);
        when(httpResponse.getCode()).thenReturn(HttpStatus.NOT_FOUND.value());
        when(httpResponse.getEntity()).thenReturn(new ByteArrayEntity(new byte[0], null));
        when(httpClient.execute(any(HttpGet.class))).thenReturn(httpResponse);

        // OHIF and ShanoirUploader read the answer as a DICOM instance: an error
        // of the PACS must not reach them disguised as a 200 with a broken body
        ResponseEntity<?> response = dicomWebService.findInstance("1.2.3", "4.5.6", "7.8.9", null);

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertNull(response.getBody());
    }

    @Test
    void findFrameForwardsPacsContentTypeToTheViewer() throws Exception {
        mockPacsFrameResponse(HttpStatus.OK.value(), PIXEL_DATA, ContentType.parse(JLS_CONTENT_TYPE));

        ResponseEntity<?> response = dicomWebService.findFrameOfStudyOfSerieOfInstance("1.2.3", "4.5.6", "7.8.9",
                "1", null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        // the viewer selects its decoder from the transfer syntax of this header
        String contentType = response.getHeaders().getFirst(HttpHeaders.CONTENT_TYPE);
        assertNotNull(contentType);
        assertTrue(contentType.contains("multipart/related"), contentType);
        assertTrue(contentType.contains("transfer-syntax=" + UID.JPEGLSLossless), contentType);
        assertEquals(PIXEL_DATA.length, response.getHeaders().getContentLength());
    }

    @Test
    void findFrameForwardsPacsErrorStatusInsteadOfAnEmptyOk() throws Exception {
        mockPacsFrameResponse(HttpStatus.NOT_FOUND.value(), new byte[0], null);

        ResponseEntity<?> response = dicomWebService.findFrameOfStudyOfSerieOfInstance("1.2.3", "4.5.6", "7.8.9",
                "1", null);

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertNull(response.getBody());
    }

    @Test
    void findFrameForwardsPartialContentOfThePacs() throws Exception {
        mockPacsFrameResponse(HttpStatus.PARTIAL_CONTENT.value(), PIXEL_DATA, ContentType.parse(JLS_CONTENT_TYPE));

        ResponseEntity<?> response = dicomWebService.findFrameOfStudyOfSerieOfInstance("1.2.3", "4.5.6", "7.8.9",
                "1", null);

        assertEquals(HttpStatus.PARTIAL_CONTENT, response.getStatusCode());
        assertNotNull(response.getBody());
    }

    @Test
    void findFrameSendsAcceptHeaderOfTheViewerToThePacs() throws Exception {
        mockPacsFrameResponse(HttpStatus.OK.value(), PIXEL_DATA, ContentType.parse(JLS_CONTENT_TYPE));

        dicomWebService.findFrameOfStudyOfSerieOfInstance("1.2.3", "4.5.6", "7.8.9", "1", VIEWER_ACCEPT);

        assertEquals(VIEWER_ACCEPT, executedRequest().getFirstHeader(HttpHeaders.ACCEPT).getValue());
    }

    @Test
    void findFrameWithoutAcceptLeavesTheTransferSyntaxChoiceToThePacs() throws Exception {
        mockPacsFrameResponse(HttpStatus.OK.value(), PIXEL_DATA, ContentType.parse(JLS_CONTENT_TYPE));

        dicomWebService.findFrameOfStudyOfSerieOfInstance("1.2.3", "4.5.6", "7.8.9", "1", null);

        assertNull(executedRequest().getFirstHeader(HttpHeaders.ACCEPT));
    }

    private static final String REJECT_URL = SERVER_URL + "/1.2.3/reject/113001%5EDCM";

    private void pacsAnswersToReject(int code, String reason, byte[] body) throws Exception {
        CloseableHttpResponse response = mock(CloseableHttpResponse.class);
        when(response.getCode()).thenReturn(code);
        lenient().when(response.getReasonPhrase()).thenReturn(reason);
        lenient().when(response.getEntity()).thenReturn(body == null ? null : new ByteArrayEntity(body, ContentType.TEXT_PLAIN));
        when(httpClient.execute(any(HttpPost.class))).thenReturn(response);
    }

    @Test
    void failedRejectReportsWhatThePacsAnswered() throws Exception {
        // dcm4chee answers 500 with the cause in the body and logs nothing: the status line alone
        // ("Internal Server Error") left an operator without any lead.
        pacsAnswersToReject(500, "Internal Server Error",
                "{\"errorMessage\":\"org.dcm4chee.arc.storage.StorageException: java.io.IOException: Pipe closed\"}"
                        .getBytes(StandardCharsets.UTF_8));

        ShanoirException e = assertThrows(ShanoirException.class,
                () -> dicomWebService.rejectExaminationFromPacs("1.2.3"));

        // the existing message is unchanged, what the PACS answered comes after it
        assertTrue(e.getMessage().startsWith(
                "500: Could not reject instance from PACS: Internal Server Error for rejectURL: " + REJECT_URL),
                e.getMessage());
        assertTrue(e.getMessage().endsWith(
                " - response: {\"errorMessage\":\"org.dcm4chee.arc.storage.StorageException: java.io.IOException: Pipe closed\"}"),
                e.getMessage());
    }

    @Test
    void failedRejectKeepsTheMessageWhenThePacsAnswersNothing() throws Exception {
        pacsAnswersToReject(500, "Internal Server Error", null);

        ShanoirException e = assertThrows(ShanoirException.class,
                () -> dicomWebService.rejectExaminationFromPacs("1.2.3"));

        assertEquals("500: Could not reject instance from PACS: Internal Server Error for rejectURL: " + REJECT_URL,
                e.getMessage());
    }

    @Test
    void failedRejectKeepsOnlyTheStartOfALongAnswerOnOneLine() throws Exception {
        String stackTrace = ("java.lang.IllegalStateException: boom\n\tat org.dcm4chee.Some.method(Some.java:1)\n").repeat(100);
        pacsAnswersToReject(500, "Internal Server Error", stackTrace.getBytes(StandardCharsets.UTF_8));

        ShanoirException e = assertThrows(ShanoirException.class,
                () -> dicomWebService.rejectExaminationFromPacs("1.2.3"));

        String answer = e.getMessage().substring(e.getMessage().indexOf(" - response: ") + " - response: ".length());
        assertTrue(answer.startsWith("java.lang.IllegalStateException: boom at org.dcm4chee.Some.method(Some.java:1)"), answer);
        assertTrue(answer.endsWith("..."), answer);
        assertTrue(answer.length() <= 503, "kept " + answer.length() + " characters");
        assertFalse(e.getMessage().contains("\n"), "the answer must stay on one log line");
    }

    @Test
    void rejectOfAStudyThePacsDoesNotHoldIsNotAnError() throws Exception {
        // nothing to reject: the examination can go on being deleted
        pacsAnswersToReject(404, "Not Found", "{\"errorMessage\":\"No instances found for rejection.\"}".getBytes(StandardCharsets.UTF_8));

        dicomWebService.rejectExaminationFromPacs("1.2.3");
    }

    private HttpGet executedRequest() throws Exception {
        ArgumentCaptor<HttpGet> httpGetCaptor = ArgumentCaptor.forClass(HttpGet.class);
        verify(httpClient).execute(httpGetCaptor.capture());
        return httpGetCaptor.getValue();
    }

    private void mockPacsFrameResponse(int code, byte[] body, ContentType contentType) throws Exception {
        CloseableHttpResponse httpResponse = mock(CloseableHttpResponse.class);
        when(httpResponse.getCode()).thenReturn(code);
        when(httpResponse.getEntity()).thenReturn(new ByteArrayEntity(body, contentType));
        when(httpClient.execute(any(HttpGet.class))).thenReturn(httpResponse);
    }

    private void mockPacsInstanceResponse(byte[] dicomBytes) throws Exception {
        CloseableHttpResponse httpResponse = mock(CloseableHttpResponse.class);
        ByteArrayEntity entity = new ByteArrayEntity(dicomBytes, null);
        when(httpResponse.getCode()).thenReturn(HttpStatus.OK.value());
        when(httpResponse.getEntity()).thenReturn(entity);
        when(httpClient.execute(any(HttpGet.class))).thenReturn(httpResponse);
    }

    private static byte[] getResponseBody(ResponseEntity<?> response) {
        ByteArrayResource resource = (ByteArrayResource) response.getBody();
        assertNotNull(resource);
        return resource.getByteArray();
    }

    private static void assertDicomPart10Preamble(byte[] body) {
        assertTrue(body.length > 132, "Response body must contain DICOM Part 10 preamble and meta header");
        assertEquals('D', body[128]);
        assertEquals('I', body[129]);
        assertEquals('C', body[130]);
        assertEquals('M', body[131]);
    }

    private static byte[] createMinimalDicomPart10(String patientName) throws IOException {
        Attributes attributes = new Attributes();
        attributes.setString(Tag.SOPClassUID, VR.UI, UID.MRImageStorage);
        attributes.setString(Tag.SOPInstanceUID, VR.UI, "1.2.3.4.5");
        attributes.setString(Tag.PatientName, VR.PN, patientName);
        attributes.setString(Tag.PatientID, VR.LO, patientName);
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        try (DicomOutputStream dicomOutputStream = new DicomOutputStream(outputStream, UID.ExplicitVRLittleEndian)) {
            dicomOutputStream.writeDataset(
                    attributes.createFileMetaInformation(UID.ExplicitVRLittleEndian), attributes);
        }
        return outputStream.toByteArray();
    }
}

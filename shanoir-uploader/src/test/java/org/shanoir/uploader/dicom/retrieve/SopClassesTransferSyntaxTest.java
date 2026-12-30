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

package org.shanoir.uploader.dicom.retrieve;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.net.ServerSocket;
import java.net.URL;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

import org.dcm4che3.data.UID;
import org.dcm4che3.net.TransferCapability;
import org.dcm4che3.net.TransferCapability.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.weasis.dicom.param.AdvancedParams;
import org.weasis.dicom.param.DicomNode;
import org.weasis.dicom.param.ListenerParams;
import org.weasis.dicom.tool.DicomListener;

/**
 * Starts the DICOM SCP of ShUp with the real sop-classes.properties, as
 * DcmRcvManager does, and checks the transfer syntaxes accepted per SOP class.
 */
public class SopClassesTransferSyntaxTest {

    private static final List<String> LITTLE_ENDIAN = List.of(
            UID.ImplicitVRLittleEndian, UID.ExplicitVRLittleEndian);

    private static final List<String> JPEG_LOSSLESS = List.of(
            UID.JPEGLosslessSV1, UID.JPEGLossless);

    private DicomListener listener;

    @BeforeEach
    void startScp() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        File storageDir = Files.createTempDirectory("shup-scp-test").toFile();
        storageDir.deleteOnExit();
        URL sopClasses = DcmRcvManager.class.getResource("/sop-classes.properties");
        assertNotNull(sopClasses);
        ListenerParams lParams = new ListenerParams(new AdvancedParams(), true,
                "{0020000D}/{0020000E}/{00080018}.dcm", sopClasses);
        listener = new DicomListener(storageDir);
        listener.start(new DicomNode("SHUP-TEST", "127.0.0.1", port), lParams);
    }

    @AfterEach
    void stopScp() {
        if (listener != null) {
            listener.stop();
        }
    }

    private List<String> acceptedTransferSyntaxes(String sopClassUID) {
        TransferCapability tc = listener.getStoreSCP().getApplicationEntity()
                .getTransferCapabilityFor(sopClassUID, Role.SCP);
        assertNotNull(tc, "SOP class not accepted: " + sopClassUID);
        return Arrays.asList(tc.getTransferSyntaxes());
    }

    @Test
    void xaAcceptsLittleEndianAndJpegLossless() {
        for (String sopClass : List.of(UID.XRayAngiographicImageStorage, UID.EnhancedXAImageStorage)) {
            List<String> ts = acceptedTransferSyntaxes(sopClass);
            assertTrue(ts.containsAll(LITTLE_ENDIAN), sopClass + " " + ts);
            assertTrue(ts.containsAll(JPEG_LOSSLESS), sopClass + " " + ts);
            // An explicit list, never "*": proprietary transfer syntaxes stay refused
            assertFalse(ts.contains("*"), sopClass + " " + ts);
        }
    }

    @Test
    void petStillAcceptsOnlyLittleEndian() {
        List<String> ts = acceptedTransferSyntaxes(UID.PositronEmissionTomographyImageStorage);
        assertTrue(ts.containsAll(LITTLE_ENDIAN), ts.toString());
        assertFalse(ts.contains("*"), ts.toString());
        assertFalse(ts.contains(UID.JPEGLosslessSV1), ts.toString());
    }

}

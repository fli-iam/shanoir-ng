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

package org.shanoir.ng.importer.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.dcm4che3.data.Attributes;
import org.dcm4che3.data.Tag;
import org.dcm4che3.data.UID;
import org.dcm4che3.data.VR;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.shanoir.ng.importer.dto.Serie;
import org.shanoir.ng.importer.strategies.datasetacquisition.CtDatasetAcquisitionStrategy;
import org.shanoir.ng.importer.strategies.datasetacquisition.GenericDatasetAcquisitionStrategy;
import org.shanoir.ng.importer.strategies.datasetacquisition.MrDatasetAcquisitionStrategy;
import org.shanoir.ng.importer.strategies.datasetacquisition.PetDatasetAcquisitionStrategy;
import org.shanoir.ng.importer.strategies.datasetacquisition.RtDatasetAcquisitionStrategy;
import org.shanoir.ng.importer.strategies.datasetacquisition.XaDatasetAcquisitionStrategy;

/**
 * Tests the choice of the dataset acquisition strategy, in particular for
 * secondary captures (e.g. PET dose reports), that must not be imported with
 * the strategy of their modality.
 */
@ExtendWith(MockitoExtension.class)
public class DatasetAcquisitionContextTest {

    private static final String USER_NAME = "test";

    @Mock
    private MrDatasetAcquisitionStrategy mrDatasetAcquisitionStrategy;

    @Mock
    private CtDatasetAcquisitionStrategy ctDatasetAcquisitionStrategy;

    @Mock
    private PetDatasetAcquisitionStrategy petDatasetAcquisitionStrategy;

    @Mock
    private XaDatasetAcquisitionStrategy xaDatasetAcquisitionStrategy;

    @Mock
    private RtDatasetAcquisitionStrategy rtDatasetAcquisitionStrategy;

    @Mock
    private GenericDatasetAcquisitionStrategy genericDatasetAcquisitionStrategy;

    @InjectMocks
    private DatasetAcquisitionContext context;

    private Serie serie(String modality, String sopClassUID) {
        Serie serie = new Serie();
        serie.setModality(modality);
        serie.setSopClassUID(sopClassUID);
        serie.setSeriesDescription("test serie");
        return serie;
    }

    private Attributes attributes(String sopClassUID) {
        Attributes attributes = new Attributes();
        attributes.setString(Tag.SeriesInstanceUID, VR.UI, "1.2.3.4.5");
        if (sopClassUID != null) {
            attributes.setString(Tag.SOPClassUID, VR.UI, sopClassUID);
        }
        return attributes;
    }

    @Test
    public void testPetSecondaryCaptureUsesGenericStrategy() throws Exception {
        Serie serie = serie("PT", UID.SecondaryCaptureImageStorage);
        Attributes attributes = attributes(UID.SecondaryCaptureImageStorage);

        context.generateFlatDatasetAcquisitionForSerie(USER_NAME, serie, 0, attributes);

        verify(genericDatasetAcquisitionStrategy).generateFlatDatasetAcquisitionForSerie(USER_NAME, serie, 0, attributes);
        verify(petDatasetAcquisitionStrategy, never())
                .generateFlatDatasetAcquisitionForSerie(anyString(), any(), anyInt(), any());
    }

    @Test
    public void testPetImageUsesPetStrategy() throws Exception {
        Serie serie = serie("PT", UID.PositronEmissionTomographyImageStorage);
        Attributes attributes = attributes(UID.PositronEmissionTomographyImageStorage);

        context.generateFlatDatasetAcquisitionForSerie(USER_NAME, serie, 0, attributes);

        verify(petDatasetAcquisitionStrategy).generateFlatDatasetAcquisitionForSerie(USER_NAME, serie, 0, attributes);
        verify(genericDatasetAcquisitionStrategy, never())
                .generateFlatDatasetAcquisitionForSerie(anyString(), any(), anyInt(), any());
    }

    @Test
    public void testCtSecondaryCaptureUsesGenericStrategy() throws Exception {
        Serie serie = serie("CT", UID.SecondaryCaptureImageStorage);
        Attributes attributes = attributes(UID.SecondaryCaptureImageStorage);

        context.generateFlatDatasetAcquisitionForSerie(USER_NAME, serie, 0, attributes);

        verify(genericDatasetAcquisitionStrategy).generateFlatDatasetAcquisitionForSerie(USER_NAME, serie, 0, attributes);
        verify(ctDatasetAcquisitionStrategy, never())
                .generateFlatDatasetAcquisitionForSerie(anyString(), any(), anyInt(), any());
    }

    @Test
    public void testIsSecondaryCaptureForAllSecondaryCaptureSopClasses() {
        String[] secondaryCaptures = {
            UID.SecondaryCaptureImageStorage,
            UID.MultiFrameSingleBitSecondaryCaptureImageStorage,
            UID.MultiFrameGrayscaleByteSecondaryCaptureImageStorage,
            UID.MultiFrameGrayscaleWordSecondaryCaptureImageStorage,
            UID.MultiFrameTrueColorSecondaryCaptureImageStorage
        };
        for (String sopClassUID : secondaryCaptures) {
            Assertions.assertTrue(DatasetAcquisitionContext.isSecondaryCapture(
                    serie("PT", null), attributes(sopClassUID)), sopClassUID);
        }
    }

    @Test
    public void testIsSecondaryCaptureUsesSerieSopClassWhenMissingInAttributes() {
        Assertions.assertTrue(DatasetAcquisitionContext.isSecondaryCapture(
                serie("PT", UID.SecondaryCaptureImageStorage), attributes(null)));
        Assertions.assertFalse(DatasetAcquisitionContext.isSecondaryCapture(
                serie("PT", UID.PositronEmissionTomographyImageStorage), attributes(null)));
    }

    @Test
    public void testIsSecondaryCaptureFalseWithoutSopClass() {
        Assertions.assertFalse(DatasetAcquisitionContext.isSecondaryCapture(serie("PT", null), attributes(null)));
        Assertions.assertFalse(DatasetAcquisitionContext.isSecondaryCapture(serie("MR", null), null));
    }
}

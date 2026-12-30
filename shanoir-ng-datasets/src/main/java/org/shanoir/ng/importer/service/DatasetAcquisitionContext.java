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

import java.util.Set;

import org.dcm4che3.data.Attributes;
import org.dcm4che3.data.Tag;
import org.dcm4che3.data.UID;
import org.shanoir.ng.dataset.model.Dataset;
import org.shanoir.ng.datasetacquisition.model.DatasetAcquisition;
import org.shanoir.ng.download.AcquisitionAttributes;
import org.shanoir.ng.importer.dto.Serie;
import org.shanoir.ng.importer.strategies.datasetacquisition.CtDatasetAcquisitionStrategy;
import org.shanoir.ng.importer.strategies.datasetacquisition.DatasetAcquisitionStrategy;
import org.shanoir.ng.importer.strategies.datasetacquisition.GenericDatasetAcquisitionStrategy;
import org.shanoir.ng.importer.strategies.datasetacquisition.MrDatasetAcquisitionStrategy;
import org.shanoir.ng.importer.strategies.datasetacquisition.PetDatasetAcquisitionStrategy;
import org.shanoir.ng.importer.strategies.datasetacquisition.RtDatasetAcquisitionStrategy;
import org.shanoir.ng.importer.strategies.datasetacquisition.XaDatasetAcquisitionStrategy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * In the strategy pattern this class represents the context.
 * The context holds the variable to the actual strategy in use, that has
 * been chosen on using the required modality.
 *
 * @author mkain
 *
 */
@Service
public class DatasetAcquisitionContext implements DatasetAcquisitionStrategy {

    private static final Set<String> SECONDARY_CAPTURE_SOP_CLASS_UIDS = Set.of(
            UID.SecondaryCaptureImageStorage,
            UID.MultiFrameSingleBitSecondaryCaptureImageStorage,
            UID.MultiFrameGrayscaleByteSecondaryCaptureImageStorage,
            UID.MultiFrameGrayscaleWordSecondaryCaptureImageStorage,
            UID.MultiFrameTrueColorSecondaryCaptureImageStorage);

    @Autowired
    private MrDatasetAcquisitionStrategy mrDatasetAcquisitionStrategy;

    @Autowired
    private CtDatasetAcquisitionStrategy ctDatasetAcquisitionStrategy;

    @Autowired
    private PetDatasetAcquisitionStrategy petDatasetAcquisitionStrategy;

    @Autowired
    private XaDatasetAcquisitionStrategy xaDatasetAcquisitionStrategy;

    @Autowired
    private RtDatasetAcquisitionStrategy rtDatasetAcquisitionStrategy;

    @Autowired
    private GenericDatasetAcquisitionStrategy genericDatasetAcquisitionStrategy;

    @Override
    public DatasetAcquisition generateDeepDatasetAcquisitionForSerie(String userName, Long subjectId, Serie serie, int rank, AcquisitionAttributes<String> dicomAttributes) throws Exception {
        DatasetAcquisitionStrategy datasetAcquisitionStrategy = selectModalityStrategy(serie, dicomAttributes.getFirstDatasetAttributes());
        return datasetAcquisitionStrategy.generateDeepDatasetAcquisitionForSerie(userName, subjectId, serie, rank, dicomAttributes);
    }

    @Override
    public DatasetAcquisition generateFlatDatasetAcquisitionForSerie(String userName, Serie serie, int rank,
            Attributes attributes) throws Exception {
        DatasetAcquisitionStrategy datasetAcquisitionStrategy = selectModalityStrategy(serie, attributes);
        return datasetAcquisitionStrategy.generateFlatDatasetAcquisitionForSerie(userName, serie, rank, attributes);
    }

    @Override
    public Dataset generateFlatDataset(Serie serie, org.shanoir.ng.importer.dto.Dataset dataset, int datasetIndex, Long subjectId, Attributes attributes) throws Exception {
        DatasetAcquisitionStrategy datasetAcquisitionStrategy = selectModalityStrategy(serie, attributes);
        return datasetAcquisitionStrategy.generateFlatDataset(serie, dataset, datasetIndex, subjectId, attributes);
    }

    // add other strategies for other modalities here
    private DatasetAcquisitionStrategy selectModalityStrategy(Serie serie, Attributes attributes) {
        DatasetAcquisitionStrategy datasetAcquisitionStrategy;
        String modality = serie.getModality();
        if (isSecondaryCapture(serie, attributes)) {
            // Screenshots (e.g. PET dose reports or statistics) carry the modality of the
            // examination, but have no acquisition geometry: a modality specific protocol
            // (e.g. PetProtocol, with mandatory voxel sizes) cannot be created for them.
            datasetAcquisitionStrategy = genericDatasetAcquisitionStrategy;
        } else if ("MR".equals(modality)) {
            datasetAcquisitionStrategy = mrDatasetAcquisitionStrategy;
        } else if ("CT".equals(modality)) {
            datasetAcquisitionStrategy = ctDatasetAcquisitionStrategy;
        } else if ("PT".equals(modality)) {
            datasetAcquisitionStrategy = petDatasetAcquisitionStrategy;
        } else if ("XA".equals(modality)) {
            datasetAcquisitionStrategy = xaDatasetAcquisitionStrategy;
        } else if ("RTSTRUCT".equals(modality) || "RTDOSE".equals(modality) || "RTPLAN".equals(modality)) {
            datasetAcquisitionStrategy = rtDatasetAcquisitionStrategy;
        } else {
            // By default we just create a generic dataset acquisition
            datasetAcquisitionStrategy = genericDatasetAcquisitionStrategy;
        }
        // Use always SeriesInstanceUID from DICOM files
        String seriesInstanceUID = attributes.getString(Tag.SeriesInstanceUID);
        serie.setSeriesInstanceUID(seriesInstanceUID);
        return datasetAcquisitionStrategy;
    }

    /**
     * Secondary capture SOP classes, whatever the modality of the serie.
     * The SOP class of the DICOM file is used first, the one of the serie otherwise.
     */
    static boolean isSecondaryCapture(Serie serie, Attributes attributes) {
        String sopClassUID = attributes != null ? attributes.getString(Tag.SOPClassUID) : null;
        if (sopClassUID == null && serie != null) {
            sopClassUID = serie.getSopClassUID();
        }
        return sopClassUID != null && SECONDARY_CAPTURE_SOP_CLASS_UIDS.contains(sopClassUID);
    }

}

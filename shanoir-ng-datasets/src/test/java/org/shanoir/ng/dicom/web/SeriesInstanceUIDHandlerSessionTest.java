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

package org.shanoir.ng.dicom.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.shanoir.ng.dataset.modality.MrDataset;
import org.shanoir.ng.dataset.model.DatasetExpression;
import org.shanoir.ng.dataset.model.DatasetExpressionFormat;
import org.shanoir.ng.dataset.repository.DatasetRepository;
import org.shanoir.ng.datasetacquisition.service.DatasetAcquisitionService;
import org.shanoir.ng.datasetfile.DatasetFile;
import org.shanoir.ng.utils.ModelsUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A datasetUID that is not in the cache yet is resolved from the database,
 * as for the first request after a restart. The controller calls the
 * handler outside any transaction, and open-in-view is off, so the lazy
 * collections of the dataset must be read inside the handler's own one.
 */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(SeriesInstanceUIDHandler.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class SeriesInstanceUIDHandlerSessionTest {

    private static final String SERIES_INSTANCE_UID = "1.2.3.4.5";

    @MockitoBean
    private DatasetAcquisitionService acquisitionService;

    @Autowired
    private SeriesInstanceUIDHandler handler;

    @Autowired
    private DatasetRepository datasetRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Long datasetId;

    @AfterEach
    void tearDown() {
        if (datasetId != null) {
            datasetRepository.deleteById(datasetId);
        }
    }

    @Test
    void resolvesADatasetUIDThatIsNotCachedOutsideATransaction() {
        datasetId = new TransactionTemplate(transactionManager).execute(status -> {
            MrDataset dataset = ModelsUtil.createMrDataset();
            DatasetFile file = new DatasetFile();
            file.setPacs(true);
            file.setPath("http://pacs/dcm4chee-arc/aets/AET/rs/studies/1.2.3/series/" + SERIES_INSTANCE_UID + "/instances/1.2.3.4.5.6");
            DatasetExpression expression = new DatasetExpression();
            expression.setDatasetExpressionFormat(DatasetExpressionFormat.DICOM);
            expression.setDataset(dataset);
            expression.getDatasetFiles().add(file);
            file.setDatasetExpression(expression);
            dataset.getDatasetExpressions().add(expression);
            return datasetRepository.save(dataset).getId();
        });

        assertEquals(SERIES_INSTANCE_UID,
                handler.resolveSeriesInstanceUID(SeriesInstanceUIDHandler.DATASET_PREFIX + datasetId));
    }
}

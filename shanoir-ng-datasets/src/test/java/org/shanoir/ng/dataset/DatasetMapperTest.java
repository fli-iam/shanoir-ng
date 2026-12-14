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

package org.shanoir.ng.dataset;

import java.text.ParseException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.shanoir.ng.dataset.dto.DatasetDTO;
import org.shanoir.ng.dataset.dto.mapper.DatasetMapper;
import org.shanoir.ng.dataset.modality.BidsDataset;
import org.shanoir.ng.dataset.modality.MrDataset;
import org.shanoir.ng.dataset.model.Dataset;
import org.shanoir.ng.dataset.model.DatasetMetadata;
import org.shanoir.ng.dataset.model.DatasetModalityType;
import org.shanoir.ng.shared.core.model.IdName;
import org.shanoir.ng.study.rights.ampq.RabbitMqStudyUserService;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Dataset mapper test.
 *
 * @author msimon
 *
 */

@SpringBootTest
@ActiveProfiles("test")
public class DatasetMapperTest {

    private static final String DATE_STR = "2018-01-01";

    private static final Long DATASET_ID = 1L;
    private static final String DATASET_NAME = "test";
    private static final String DATASET_GENERATED_NAME = "1 " + DATE_STR + " MR";

    @MockitoBean
    private ConnectionFactory connectionFactory;

    @MockitoBean
    private RabbitMqStudyUserService rabbitMqStudyUserService;

    @Autowired
    private DatasetMapper datasetMapper;

    @Test
    public void datasetsToIdNameDTOsTest() throws ParseException {
        final List<IdName> datasetDTOs = datasetMapper.datasetsToIdNameDTOs(Arrays.asList(createDataset()));
        Assertions.assertNotNull(datasetDTOs);
        Assertions.assertTrue(datasetDTOs.size() == 1);
        Assertions.assertTrue(DATASET_ID.equals(datasetDTOs.get(0).getId()));
    }

    @Test
    public void datasetToDatasetDTODTOTest() throws ParseException {
        final DatasetDTO datasetDTO = datasetMapper.datasetToDatasetDTOWithMetadata(createDataset());
        Assertions.assertNotNull(datasetDTO);
        Assertions.assertTrue(DATASET_ID.equals(datasetDTO.getId()));
        Assertions.assertTrue(DATASET_NAME.equals(datasetDTO.getOriginMetadata().getName()));
    }

    @Test
    public void bidsDatasetToDatasetDTOWithMetadataTest() {
        final BidsDataset dataset = new BidsDataset();
        dataset.setId(DATASET_ID);
        dataset.setOriginMetadata(new DatasetMetadata());
        dataset.setBidsDataType("eeg");
        dataset.setFileNames(List.of("sub-4_ses-7_electrodes.tsv"));
        final List<DatasetDTO> datasetDTOs = datasetMapper.datasetListToDatasetDTOListWithMetadata(List.of(dataset));
        Assertions.assertEquals("eeg", datasetDTOs.get(0).getBidsDataType());
        Assertions.assertEquals(List.of("sub-4_ses-7_electrodes.tsv"), datasetDTOs.get(0).getFileNames());
    }

    @Test
    public void nonBidsDatasetHasNoBidsDataTypeTest() throws ParseException {
        final DatasetDTO datasetDTO = datasetMapper.datasetToDatasetDTOWithMetadata(createDataset());
        Assertions.assertNull(datasetDTO.getBidsDataType());
        Assertions.assertNull(datasetDTO.getFileNames());
    }

    @Test
    public void datasetToIdNameDTOTest() throws ParseException {
        final IdName datasetDTO = datasetMapper.datasetToIdNameDTO(createDataset());
        Assertions.assertNotNull(datasetDTO);
        Assertions.assertTrue(DATASET_ID.equals(datasetDTO.getId()));
        Assertions.assertTrue(DATASET_NAME.equals(datasetDTO.getName()));
    }

    @Test
    public void datasetWithoutNameToIdNameDTOTest() throws ParseException {
        final Dataset dataset = createDataset();
        dataset.getOriginMetadata().setName(null);
        final IdName datasetDTO = datasetMapper.datasetToIdNameDTO(dataset);
        Assertions.assertNotNull(datasetDTO);
        Assertions.assertTrue(DATASET_ID.equals(datasetDTO.getId()));
        Assertions.assertTrue(DATASET_GENERATED_NAME.equals(datasetDTO.getName()));
    }

    private Dataset createDataset() throws ParseException {
        final Dataset dataset = new MrDataset();
        dataset.setCreationDate(LocalDate.parse(DATE_STR));
        dataset.setOriginMetadata(new DatasetMetadata());
        dataset.getOriginMetadata().setDatasetModalityType(DatasetModalityType.MR_DATASET);
        dataset.setId(DATASET_ID);
        dataset.getOriginMetadata().setName(DATASET_NAME);
        return dataset;
    }

}

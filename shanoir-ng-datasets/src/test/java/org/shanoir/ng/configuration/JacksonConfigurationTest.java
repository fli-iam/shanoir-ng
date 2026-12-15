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

package org.shanoir.ng.configuration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import org.junit.jupiter.api.Test;
import org.shanoir.ng.study.rights.StudyUser;
import org.shanoir.ng.study.rights.command.CommandType;
import org.shanoir.ng.study.rights.command.StudyUserCommand;

import tools.jackson.databind.json.JsonMapper;

class JacksonConfigurationTest {

    private final JsonMapper mapper = new JacksonConfiguration().jsonMapper();

    @Test
    void readsStudyUserCommands() {
        String json = "[{\"type\":\"CREATE\",\"studyUser\":{\"id\":3,\"studyId\":1,\"userId\":2,\"userName\":\"jdoe\"}}]";

        StudyUserCommand[] commands = mapper.readValue(json, StudyUserCommand[].class);

        assertEquals(1, commands.length);
        assertEquals(CommandType.CREATE, commands[0].getType());
        StudyUser studyUser = assertInstanceOf(StudyUser.class, commands[0].getStudyUser());
        assertEquals(1L, studyUser.getStudyId());
        assertEquals(2L, studyUser.getUserId());
        assertEquals("jdoe", studyUser.getUserName());
    }

}

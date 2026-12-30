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

package org.shanoir.ng.shared.configuration;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.Date;
import java.util.List;

import org.hibernate.tool.schema.internal.script.MultiLineSqlScriptExtractor;
import org.hibernate.tool.schema.internal.script.SingleLineSqlScriptExtractor;
import org.shanoir.ng.shared.email.EmailBase;
import org.shanoir.ng.shared.email.EmailDatasetImportFailed;
import org.shanoir.ng.shared.email.EmailDatasetsImported;
import org.shanoir.ng.shared.email.EmailStudy;
import org.shanoir.ng.shared.email.EmailStudyUsersAdded;
import org.shanoir.ng.shared.email.StudyInvitationEmail;
import org.shanoir.ng.shared.event.ShanoirEvent;
import org.shanoir.ng.study.rights.command.StudyUserCommand;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.amqp.support.converter.ContentTypeDelegatingMessageConverter;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.SimpleMessageConverter;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.aot.hint.TypeReference;
import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;

@Configuration
@RegisterReflectionForBinding({
        ContentTypeDelegatingMessageConverter.class,
        EmailBase.class,
        EmailDatasetsImported.class,
        EmailDatasetImportFailed.class,
        EmailStudy.class,
        EmailStudyUsersAdded.class,
        JacksonJsonMessageConverter.class,
        RabbitTemplate.class,
        ShanoirEvent.class,
        SimpleMessageConverter.class,
        StudyInvitationEmail.class,
        StudyUserCommand.class
})
@ImportRuntimeHints(NativeImageHintsConfiguration.NativeImageHints.class)
public class NativeImageHintsConfiguration {

    public static class NativeImageHints implements RuntimeHintsRegistrar {
        @Override
        public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
            // Bare "name" entries: type is registered, no members
            hints.reflection().registerType(TypeReference.of("org.shanoir.ng.shared.hateoas.Link"));
            hints.reflection().registerType(TypeReference.of("org.shanoir.ng.shared.hateoas.Links"));

            List.of(Date.class, Timestamp.class, Number.class, Integer.class,
                    Boolean.class, BigDecimal.class)
                    .forEach(type -> hints.reflection().registerType(type));

            // Long also needs its fields (serialVersionUID)
            hints.resources().registerPattern("shanoir-shared.yml");
            hints.resources().registerPattern("data.sql");
            hints.resources().registerPattern("scripts/data.sql");
            hints.reflection().registerType(Long.class, MemberCategory.ACCESS_DECLARED_FIELDS);
            hints.reflection().registerType(
                    RabbitTemplate.class,
                    MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                    MemberCategory.INVOKE_DECLARED_METHODS);
            hints.reflection().registerType(
                    SimpleRabbitListenerContainerFactory.class,
                    MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                    MemberCategory.INVOKE_DECLARED_METHODS);
            hints.reflection().registerType(
                    ContentTypeDelegatingMessageConverter.class,
                    MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                    MemberCategory.INVOKE_DECLARED_METHODS);
            hints.reflection().registerType(
                    JacksonJsonMessageConverter.class,
                    MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                    MemberCategory.INVOKE_DECLARED_METHODS);
            hints.reflection().registerType(
                    SimpleMessageListenerContainer.class,
                    MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                    MemberCategory.INVOKE_DECLARED_METHODS);
            hints.reflection().registerType(
                    ConnectionFactory.class,
                    MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                    MemberCategory.INVOKE_DECLARED_METHODS);
            hints.reflection().registerType(
                    MultiLineSqlScriptExtractor.class,
                    MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                    MemberCategory.INVOKE_DECLARED_METHODS);
            hints.reflection().registerType(
                    SingleLineSqlScriptExtractor.class,
                    MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                    MemberCategory.INVOKE_DECLARED_METHODS);
            hints.proxies().registerJdkProxy(
                    org.hibernate.procedure.spi.ProcedureCallImplementor.class,
                    org.hibernate.result.spi.ResultContext.class,
                    org.hibernate.query.spi.QueryImplementor.class,
                    org.hibernate.query.SelectionQuery.class,
                    org.hibernate.query.spi.DomainQueryExecutionContext.class,
                    org.hibernate.query.CommonQueryContract.class);
        }
    }

}

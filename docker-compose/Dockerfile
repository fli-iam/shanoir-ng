# Shanoir NG - Import, manage and share neuroimaging data
# Copyright (C) 2009-2024 Inria - https://www.inria.fr/
# Contact us on https://project.inria.fr/shanoir/
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# You should have received a copy of the GNU General Public License
# along with this program. If not, see https://www.gnu.org/licenses/gpl-3.0.html


################ base debian image #########################################

FROM debian:bookworm AS base-debian

# - disable the automatic "apt-get clean" command (because we mount
#   /var/cache/apt from an external volume to speed-up the build)
# - run "apt-get update" now (to avoid downloading the lists multiple times)
RUN rm /etc/apt/apt.conf.d/docker-clean \
    && apt-get update -qq



################ common image for the java microservices ###################
# - we use the temurin packages because they are more up-to-date that the
#   debian packages
# - we use the system ssl trust store at /etc/ssl/certs/java/cacerts
#   (rather that temurin's default /etc/ssl/certs/adoptium/cacerts)
#   to keep the location independent of the implementation (in case users need
#   to mount it from an external volume)
FROM base-debian AS adoptium-key
RUN --mount=type=cache,target=/var/cache/apt,sharing=locked \
    apt-get update -qq && apt-get install -qqy wget gnupg
RUN wget -qO - https://packages.adoptium.net/artifactory/api/gpg/key/public \
    | gpg --dearmor > /adoptium.gpg

FROM base-debian AS base-debian-with-adoptium
COPY --link --from=adoptium-key /adoptium.gpg /etc/apt/keyrings/
RUN --mount=type=cache,target=/var/cache/apt,sharing=locked \
    apt-get update -qq && apt install -qqy apt-transport-https ca-certificates \
    && echo "deb [signed-by=/etc/apt/keyrings/adoptium.gpg]" \
            "https://packages.adoptium.net/artifactory/deb" \
            "$(awk -F= '/^VERSION_CODENAME/{print$2}' /etc/os-release) main" \
    | tee /etc/apt/sources.list.d/adoptium.list

FROM base-debian-with-adoptium AS jdk
RUN mkdir -pv /var/log/shanoir-ng-logs
RUN chmod 777 /var/log/shanoir-ng-logs
RUN --mount=type=cache,target=/var/cache/apt,sharing=locked \
    apt-get update -qq && apt-get install -qqy temurin-25-jdk maven bzip2 git libatomic1

FROM base-debian-with-adoptium AS base-microservice
RUN --mount=type=cache,target=/var/cache/apt,sharing=locked \
    apt-get update -qq \
    && apt-get install -qqy temurin-25-jre ca-certificates-java \
    && update-ca-certificates
COPY --link \
    common/entrypoint_common \
    common/oneshot \
    /usr/bin/
ENTRYPOINT ["/bin/entrypoint", "java", "-Djava.security.egd=file:/dev/urandom", \
    "-Djavax.net.ssl.trustStore=/etc/ssl/certs/java/cacerts", \
    "-Djavax.net.ssl.trustStorePassword=changeit"]

################ init-cert-and-logs ########################################
FROM base-microservice AS init-cert-and-logs
RUN --mount=type=cache,target=/var/cache/apt,sharing=locked \
    apt-get update -qq && apt-get install -qqy openssl
COPY --link common/entrypoint_cert_init /usr/bin/
COPY --link common/entrypoint_common    /usr/bin/
RUN chmod +x /usr/bin/entrypoint_cert_init /usr/bin/entrypoint_common
ENTRYPOINT ["/usr/bin/entrypoint_cert_init"]

################ integration-tests ########################################
FROM base-microservice AS integration-tests
RUN --mount=type=cache,target=/var/cache/apt,sharing=locked \
    apt-get update -qq && apt-get install -qqy openssl
COPY --link --chmod=0755 integration-tests/entrypoint /usr/local/bin/run-integration-tests
COPY --link integration-tests/shanoir-uploader-tests.jar /app/shanoir-uploader-tests.jar
RUN mkdir -p /config /reports
WORKDIR /app
ENV SHANOIR_PROFILE=dev
# credentials are provided at runtime, e.g. via --env-file docker.env
# replaces the ENTRYPOINT inherited from base-microservice
ENTRYPOINT ["/usr/local/bin/run-integration-tests"]
CMD []

################ datasets ##################################################

FROM alpine:3.25 AS datasets-download

# Installation of dcm4che into /opt/dcm4che to manage the store-scu into the
# PACS dcm4che-arc light, use version 5.31.1 to comply with entire library usage
# Downloaded from the dcm4che Maven repository (much faster than SourceForge)
# https://www.dcm4che.org/maven2/org/dcm4che/dcm4che-assembly/
ARG DCM4CHE_VERSION=5.31.1
ARG DCM4CHE_SHA1=76a3692c61e7a9f20942dc8722da3d0e60367bcc
RUN wget -qO /dcm4che-bin.zip \
        "https://www.dcm4che.org/maven2/org/dcm4che/dcm4che-assembly/${DCM4CHE_VERSION}/dcm4che-assembly-${DCM4CHE_VERSION}-bin.zip" \
    && echo "${DCM4CHE_SHA1}  /dcm4che-bin.zip" | sha1sum -c - \
    && mkdir -p /target/opt && cd /target/opt \
    && unzip /dcm4che-bin.zip && mv dcm4che-* dcm4che \
    && rm    /dcm4che-bin.zip

# Extract the zstd-jni native lib at build time: at runtime zstd-jni would
# extract it into java.io.tmpdir, which fails when /tmp is mounted noexec
FROM alpine:3.25 AS datasets-zstd
ARG TARGETARCH
COPY datasets/shanoir-ng-datasets.jar /ms.jar
RUN apk add --no-cache unzip \
    && case "$TARGETARCH" in arm64) arch=aarch64 ;; *) arch=amd64 ;; esac \
    && unzip -p /ms.jar 'BOOT-INF/lib/zstd-jni-*.jar' > /zstd-jni.jar \
    && mkdir -p /target/opt/zstd \
    && unzip -p /zstd-jni.jar "linux/$arch/libzstd-jni-*.so" > /target/opt/zstd/libzstd-jni.so \
    && test -s /target/opt/zstd/libzstd-jni.so

FROM base-microservice AS datasets

RUN --mount=type=cache,target=/var/cache/apt,sharing=locked \
    apt-get update -qq \
    && apt-get install -qqy \
    pigz \
    gzip \
    locales \
    locales-all

# take care of path
ENV PATH=/opt/dcm4che/bin:$PATH
ENV LC_ALL=en_US.UTF-8
ENV LANG=en_US.UTF-8
ENV LANGUAGE=en_US.UTF-8

# install the files from the 'dowloader' stage
COPY --link --from=datasets-download /target/. /
COPY --link --from=datasets-zstd /target/. /

COPY --link datasets/entrypoint /usr/bin/
COPY --link datasets/shanoir-ng-datasets.jar shanoir-ng-datasets.jar

# Use the below line for remote debugging
#CMD ["-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=0.0.0.0:9914", "-Dspring.aot.enabled=false", "-jar", "/shanoir-ng-datasets.jar"]
CMD ["-Dspring.aot.enabled=false", "-jar", "/shanoir-ng-datasets.jar"]



################ import ####################################################

FROM base-microservice AS import

COPY --link import/entrypoint /usr/bin/
COPY --link import/shanoir-ng-import.jar shanoir-ng-import.jar

# Use the below line for remote debugging
#CMD ["-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=0.0.0.0:9913", "-Dspring.aot.enabled=true", "-jar", "/shanoir-ng-import.jar"]
CMD ["-Dspring.aot.enabled=true", "-jar", "/shanoir-ng-import.jar"]



################ nifti-conversion ##########################################

FROM base-debian AS nifti-conversion-conda

RUN --mount=type=cache,target=/var/cache/apt,sharing=locked,id=apt-conda \
    apt-get -qqy update \
    && apt-get -qqy --no-install-recommends install curl ca-certificates

# Install miniconda
RUN --mount=type=cache,target=/opt/miniconda3/pkgs \
    curl -LSsf -o miniconda.sh https://repo.anaconda.com/miniconda/Miniconda3-py311_24.1.2-0-Linux-x86_64.sh \
    && bash miniconda.sh -fb -p /opt/miniconda3 \
    && rm   miniconda.sh

# Install dicomifier
RUN --mount=type=cache,target=/opt/miniconda3/pkgs \
    /opt/miniconda3/bin/conda install -c conda-forge dicomifier -y


FROM base-debian AS nifti-conversion-builder

RUN --mount=type=cache,target=/var/cache/apt,sharing=locked,id=apt-builder \
    apt-get -qqy update \
    && apt-get -qqy install \
        build-essential \
        curl \
        cmake \
        git \
        pkg-config

# Compile DCM2NIIX from source
ENV DCM2NIIX_VERSION=v1.0.20210317
RUN mkdir /src && cd /src \
    && curl -LSsf https://github.com/rordenlab/dcm2niix/archive/refs/tags/$DCM2NIIX_VERSION.tar.gz \
    | tar zx \
    && cd dcm2niix-* && mkdir build \
    && cd build && cmake .. && make -j4 && make install DESTDIR=/target

# Install mri_conv
RUN mkdir -p /target/opt/nifti-converters/mriconverter \
    && cd       /target/opt/nifti-converters/mriconverter \
    && curl -LSsf https://github.com/populse/mri_conv/archive/refs/heads/master.tar.gz \
    | tar zx --strip-components 1 \
    && chmod 0755 . \
    && chmod 0644 MRIFileManager/MRIManager.jar


FROM base-microservice AS nifti-conversion

# xvfb+gtk2 needed by mri_conv (headless mode not supported by DicomToNifti)
# see: https://populse.github.io/mri_conv/Installation/installation.html#scriptwithoutGUI
RUN --mount=type=cache,target=/var/cache/apt,sharing=locked \
    apt-get update -qqy \
    && apt-get install -qqy \
    libgdcm-tools \
    locales \
    locales-all \
    jq \
    libgtk2.0-0 \
    temurin-21-jre \
    pigz \
    xvfb

# Copy converters files
COPY --link --chmod=0755 nifti-conversion/external/dcm2nii/linux/31MARCH2008/dcm2nii /opt/nifti-converters/dcm2nii_2008-03-31
COPY --link --chmod=0755 nifti-conversion/external/dcm2nii/linux/dcm2nii             /opt/nifti-converters/dcm2nii_2014-08-04
COPY --link --chmod=0755 nifti-conversion/external/mcverter/linux/mcverter_*         /opt/nifti-converters/
COPY --link              nifti-conversion/external/mcverter/linux/lib/lib*.so.*      /usr/local/lib/x86_64-linux-gnu/
RUN mkdir -m 1777 \
    /.dcm2nii_2008-03-31 \
    /.dcm2nii_2014-08-04

# install animaConvertImage to convert Analyze format into nifti
COPY --link --chmod=0755 nifti-conversion/external/anima/animaConvertImage /usr/local/bin/

# install the binaries built in the 'builder' & 'conda' stages
COPY --link --from=nifti-conversion-builder /target/. /
COPY --link --from=nifti-conversion-conda   /opt/miniconda3 /opt/miniconda3

# update the ld cache (so that the new libraries can be loaded)
RUN ldconfig

# install the microservice
COPY --link nifti-conversion/nifti-conversion.jar nifti-conversion.jar
COPY --link nifti-conversion/entrypoint /usr/bin/

ENV LC_ALL=fr_FR.UTF-8
ENV LANG=fr_FR.UTF-8
ENV LANGUAGE=fr_FR.UTF-8
ENV PATH="/opt/miniconda3/bin:${PATH}"

CMD ["-Dspring.aot.enabled=true", "-jar", "/nifti-conversion.jar"]



################ preclinical ###############################################

FROM base-microservice AS preclinical

COPY --link preclinical/shanoir-ng-preclinical.jar shanoir-ng-preclinical.jar
COPY --link preclinical/entrypoint /usr/bin/

# Use the below line for remote debugging
#CMD ["-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=0.0.0.0:9915", "-Dspring.aot.enabled=true", "-jar", "/shanoir-ng-preclinical.jar", "-Xmx6g", "-Xms1g"]
CMD ["-Dspring.aot.enabled=true", "-jar", "/shanoir-ng-preclinical.jar", "-Xmx6g", "-Xms1g"]



################ studies ###################################################

FROM base-microservice AS studies

COPY --link studies/shanoir-ng-studies.jar shanoir-ng-studies.jar
COPY --link studies/entrypoint /usr/bin/

# Use the below line for remote debugging
#CMD ["-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=0.0.0.0:9912", "-Dspring.aot.enabled=true", "-jar", "/shanoir-ng-studies.jar"]
CMD ["-Dspring.aot.enabled=true", "-jar", "/shanoir-ng-studies.jar"]



################ users #####################################################

FROM base-microservice AS users

RUN --mount=type=cache,target=/var/cache/apt,sharing=locked \
    apt-get update -qq && apt-get install -qqy openssl

COPY --link users/shanoir-ng-users.jar shanoir-ng-users.jar
COPY --link users/entrypoint /usr/bin/
RUN chmod +x /usr/bin/entrypoint /usr/bin/entrypoint_common

ENV	\
	kc.admin.client.client.id="admin-cli"	\
	kc.admin.client.realm="master"

# Use the below line for remote debugging
#CMD ["-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=0.0.0.0:9911", "-Dspring.aot.enabled=true", "-jar", "/shanoir-ng-users.jar", "--syncAllUsersToKeycloak=true"]
CMD ["-Dspring.aot.enabled=true", "-jar", "/shanoir-ng-users.jar"]



################ keycloak ##################################################

FROM quay.io/keycloak/keycloak:26.8.3 AS keycloak-base

# keycloak options (https://www.keycloak.org/server/all-config)
#
# Here we list only the variables that need to be set at both runtime *and* at
# buildtime ("kc.sh build"). If they do not have the same values then the
# quarkus image has to be rebuilt at runtime, which delays container startup
# with a message like: "(Quarkus augmentation completed in 180315ms)"
#
# The relevant variables can be listed with: /opt/keycloak/bin/kc.sh show-config
#
# All other variables are set in the entrypoint.
ENV KC_DB="mariadb" \
    KC_LOG="console,file" \
    KC_HTTP_RELATIVE_PATH="/auth"

#
# Use builder to integrate custom provider
#
FROM keycloak-base AS keycloak-builder

# note: mtime is overriden to prevent unwanted rebuilds at runtime
# see: https://www.keycloak.org/server/containers#_known_issues_with_docker
COPY --chown=keycloak:keycloak --chmod=644 keycloak/shanoir-ng-keycloak-auth.jar /opt/keycloak/providers
RUN touch -m --date=@1743465600 /opt/keycloak/providers/*

WORKDIR /opt/keycloak
RUN /opt/keycloak/bin/kc.sh build

#
# Create actual image, based on builder before
#
FROM keycloak-base AS keycloak

COPY --from=keycloak-builder /opt/keycloak/ /opt/keycloak/
# themes are owned by root and not writable by the keycloak user (octal mode: symbolic
# modes need Dockerfile syntax >= 1.14)
COPY --chmod=0755 keycloak/themes/. /opt/keycloak/themes
COPY keycloak/cfg/. /opt/keycloak/
RUN  mkdir /opt/keycloak/data/log

COPY common/entrypoint_common /usr/bin/
COPY keycloak/entrypoint      /usr/bin/

ENTRYPOINT ["/bin/entrypoint", "/opt/keycloak/bin/kc.sh"]
CMD []



################ nginx #####################################################

FROM ohif/app:v3.12.5 AS ohif-viewer

FROM ghcr.io/videpe/videpe:1.0.0 AS videpe-viewer

FROM nginx AS nginx

COPY --link \
    nginx/http.conf \
    nginx/https.conf \
    nginx/nginx.conf \
    nginx/shanoir.template.conf \
    nginx/shanoir.template.dev.conf \
    nginx/shanoir.template.prod.conf \
    nginx/shanoir.template.keycloak-full.conf \
    nginx/shanoir.template.keycloak-limited.conf \
    nginx/viewer.template.conf \
    /etc/nginx/

COPY --link \
    nginx/ohif/app-config.js \
    nginx/ohif/ohif.template.conf \
    /etc/nginx/ohif/
COPY --link --from=ohif-viewer /usr/share/nginx/html/. /etc/nginx/ohif/html/

COPY --link \
    nginx/videpe/app-config.js \
    nginx/videpe/videpe.template.conf \
    /etc/nginx/videpe/
COPY --link --from=videpe-viewer /usr/share/nginx/html/videpe/. /etc/nginx/videpe/html/videpe/

COPY --link common/entrypoint_common /usr/bin/
COPY --link nginx/entrypoint         /usr/bin/

COPY --link nginx/webapp/ /etc/nginx/html/

ENTRYPOINT ["/bin/entrypoint"]
CMD ["nginx", "-g", "daemon off;"]



################ front-dev #################################################

FROM node:26-alpine3.24 AS front-dev

WORKDIR /app

RUN npm install -g @angular/cli@22.3.0



################ database ##################################################

FROM mariadb:11.4 AS database

COPY --link --chmod=0755 \
    database/1_create_databases.sh \
    database/2_add_users.sql \
    /docker-entrypoint-initdb.d/

CMD ["mariadb"]



################ database-migrations #######################################

FROM mariadb:11.4 AS database-migrations

COPY --link --chmod=0755 database-migrations/shanoir-entrypoint.sh /
COPY --link database-migrations/db-changes /opt/db-changes
COPY --link database-migrations/db-init-procedures /opt/db-init-procedures

ENTRYPOINT ["/shanoir-entrypoint.sh"]
CMD []



################ keycloak-database ##################################################

FROM mariadb:11.4 AS keycloak-database

COPY --link --chmod=0755 keycloak-database/1_add_users.sql /docker-entrypoint-initdb.d/



################ solr ###############################################################

FROM solr:8.1 AS solr

USER root
RUN mkdir -p /etc/shanoir-core-template \
    && chown solr:solr /etc/shanoir-core-template
USER solr

COPY --link solr/core /etc/shanoir-core-template/
COPY --link solr/entrypoint /usr/bin/

ENTRYPOINT ["/usr/bin/entrypoint"]
CMD ["solr-precreate", "shanoir", "/etc/shanoir-core-template"]



################ BIDS validator #####################################################
# ---- stage: cache validator deps
# Deno version pinned: npm resolution behaviour changes between Deno releases
FROM denoland/deno:debian-2.9.7 AS deno_cache

# Force Deno to store its cache here
ENV DENO_DIR=/deno

ARG BIDS_VALIDATOR_VERSION=2.2.10

# Pre-fetch into Deno cache. "deno cache" alone misses npm packages that "deno run" resolves
# (e.g. a newer which-typed-array), so also run the validator once with the worker's exact flags
RUN deno cache jsr:@bids/validator@${BIDS_VALIDATOR_VERSION} \
    && deno run --node-modules-dir=none -ERWN jsr:@bids/validator@${BIDS_VALIDATOR_VERSION} --version


# ---- stage: runtime
FROM node:26-trixie-slim AS bids-validator

# Copy deno binary
COPY --from=deno_cache /usr/bin/deno /usr/local/bin/deno

# Copy the populated DENO_DIR
COPY --from=deno_cache /deno /deno
ENV DENO_DIR=/deno

WORKDIR /app
RUN npm i amqplib@0.10.9
COPY bids-validator/worker.js /app/worker.js

ENV BIDS_VALIDATOR_VERSION=2.2.10
ENV NO_COLOR=1

CMD ["node", "worker.js"]

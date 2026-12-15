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

// This file can be replaced during build by using the `fileReplacements` array.
// `ng build --prod` replaces `environment.ts` with `environment.prod.ts`.
// The list of file replacements can be found in `angular.json`.

export const environment = {
    production: false,
    keycloakUrl: window["env"]["keycloakUrl"] || "https://shanoir-ng-nginx/auth",
    ohifUrl: window["env"]["ohifUrl"] || "https://viewer",
    videpeUrl: window["env"]["videpeUrl"] || "https://videpe",
    vipUrl: window["env"]["vipUrl"] || "https://vip.creatis.insa-lyon.fr",
    dpoMail: window["env"]["dpoMail"] || "dpo@inria.fr",
    contactMail: window["env"]["contactMail"] || "developers_shanoir@inria.fr",
    instanceName: window["env"]["instanceName"] || "",
    shanoirMailSupplierBlacklist: window["env"]["shanoirMailSupplierBlacklist"]
};

/*
 * For easier debugging in development mode, you can import the following file
 * to ignore zone related error stack frames such as `zone.run`, `zoneDelegate.invokeTask`.
 *
 * This import should be commented out in production mode because it will have a negative impact
 * on performance if an error is thrown.
 */
// import 'zone.js/plugins/zone-error';  // Included with Angular CLI.

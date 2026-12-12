export type HttpMethod = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';

export interface SatuSehatPathVar {
  key: string;
  defaultValue: string;
  description: string;
}

export interface SatuSehatQueryParam {
  key: string;
  defaultValue: string;
  systemPrefix?: string;
  enabled: boolean;
  description: string;
}

export interface SatuSehatUrlEncodedField {
  key: string;
  value: string;
}

export interface SatuSehatExampleRef {
  index: number;
  name: string;
  code: number;
  status: string;
}

export interface SatuSehatOperation {
  id: string;
  resource: string;
  subGroup?: string;
  name: string;
  method: HttpMethod;
  pathTemplate: string;
  isAuthEndpoint: boolean;
  isExampleOnly: boolean;
  pathVars: SatuSehatPathVar[];
  queryParams: SatuSehatQueryParam[];
  bodyTemplate: string;
  urlencoded: SatuSehatUrlEncodedField[];
  templateVars: string[];
  exampleRefs: SatuSehatExampleRef[];
}

export interface SatuSehatCatalog {
  collectionName: string;
  resources: string[];
  operations: SatuSehatOperation[];
}

export interface SatuSehatExampleItem {
  index: number;
  name: string;
  code: number;
  status: string;
  body: unknown;
}

export type SessionVarsMap = Record<string, string>;

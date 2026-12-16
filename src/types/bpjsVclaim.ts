export type VClaimHttpMethod = 'GET' | 'POST' | 'PUT' | 'DELETE';

export type VClaimParamKind = 'text' | 'date' | 'select';

export interface VClaimParamOption {
  value: string;
  label: string;
}

export interface VClaimParamDef {
  key: string;
  label: string;
  placeholder?: string;
  defaultValue: string;
  kind?: VClaimParamKind;
  required?: boolean;
  helperText?: string;
  options?: VClaimParamOption[];
}

export interface VClaimEndpoint {
  id: string;
  moduleId: VClaimModuleId;
  method: VClaimHttpMethod;
  title: string;
  path: string;
  description: string;
  contentType: 'application/json; charset=utf-8' | 'Application/x-www-form-urlencoded';
  params: VClaimParamDef[];
  defaultBody?: Record<string, unknown>;
  bodyNotes?: string;
}

export type VClaimModuleId =
  | 'peserta'
  | 'sep'
  | 'rujukan'
  | 'rencana-kontrol'
  | 'monitoring'
  | 'lpk'
  | 'prb'
  | 'referensi';

export interface VClaimModule {
  id: VClaimModuleId;
  name: string;
  shortDesc: string;
  icon: string;
  endpoints: VClaimEndpoint[];
}

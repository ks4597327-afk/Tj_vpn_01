import { GoogleServiceAccountAuth } from './googleAuth.js';

export type FirestoreValue =
  | { nullValue: null }
  | { booleanValue: boolean }
  | { integerValue: string }
  | { doubleValue: number }
  | { timestampValue: string }
  | { stringValue: string }
  | { mapValue: { fields?: Record<string, FirestoreValue> } }
  | { arrayValue: { values?: FirestoreValue[] } };

export interface FirestoreDocument {
  name: string;
  fields?: Record<string, FirestoreValue>;
  createTime?: string;
  updateTime?: string;
}

export class FirestoreRestError extends Error {
  constructor(
    public readonly statusCode: number,
    public readonly grpcStatus: string | undefined,
    message: string,
  ) {
    super(message);
  }
}

export function encodeFirestoreValue(value: unknown): FirestoreValue {
  if (value === null || value === undefined) {
    return { nullValue: null };
  }
  if (typeof value === 'boolean') {
    return { booleanValue: value };
  }
  if (typeof value === 'number') {
    if (Number.isInteger(value)) {
      return { integerValue: String(value) };
    }
    return { doubleValue: value };
  }
  if (value instanceof Date) {
    return { timestampValue: value.toISOString() };
  }
  if (typeof value === 'string') {
    return { stringValue: value };
  }
  if (Array.isArray(value)) {
    return {
      arrayValue: {
        values: value.map((item) => encodeFirestoreValue(item)),
      },
    };
  }
  if (typeof value === 'object') {
    const fields: Record<string, FirestoreValue> = {};
    for (const [k, v] of Object.entries(value as Record<string, unknown>)) {
      if (v !== undefined) {
        fields[k] = encodeFirestoreValue(v);
      }
    }
    return { mapValue: { fields } };
  }
  return { stringValue: String(value) };
}

export function encodeFirestoreFields(data: Record<string, unknown>): Record<string, FirestoreValue> {
  const fields: Record<string, FirestoreValue> = {};
  for (const [key, value] of Object.entries(data)) {
    if (value !== undefined) {
      fields[key] = encodeFirestoreValue(value);
    }
  }
  return fields;
}

export function decodeFirestoreValue(value: FirestoreValue | undefined): unknown {
  if (!value) return undefined;
  if ('nullValue' in value) return null;
  if ('booleanValue' in value) return value.booleanValue;
  if ('integerValue' in value) return Number(value.integerValue);
  if ('doubleValue' in value) return Number(value.doubleValue);
  if ('timestampValue' in value) return value.timestampValue;
  if ('stringValue' in value) return value.stringValue;
  if ('mapValue' in value) {
    return decodeFirestoreFields(value.mapValue.fields);
  }
  if ('arrayValue' in value) {
    return (value.arrayValue.values ?? []).map((item) => decodeFirestoreValue(item));
  }
  return undefined;
}

export function decodeFirestoreFields(
  fields?: Record<string, FirestoreValue>,
): Record<string, unknown> {
  const result: Record<string, unknown> = {};
  if (!fields) return result;
  for (const [key, val] of Object.entries(fields)) {
    result[key] = decodeFirestoreValue(val);
  }
  return result;
}

export function documentIdFromName(name: string): string {
  const idx = name.lastIndexOf('/');
  return idx >= 0 ? name.slice(idx + 1) : name;
}

export function generateFirestoreAutoId(): string {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789';
  const bytes = new Uint8Array(20);
  crypto.getRandomValues(bytes);
  let out = '';
  for (let i = 0; i < bytes.length; i += 1) {
    out += alphabet[bytes[i] % alphabet.length];
  }
  return out;
}

export interface FirestoreRestClientOptions {
  projectId: string;
  databaseId?: string;
  googleAuth?: GoogleServiceAccountAuth;
  emulatorHost?: string;
  fetchImpl?: typeof fetch;
}

export interface CommitWriteOptions {
  docPath: string;
  fields: Record<string, unknown>;
  updateMaskPaths?: string[];
  serverTimestampFields?: string[];
  mustNotExist?: boolean;
}

export interface StructuredQueryFilter {
  field: string;
  op: 'EQUAL';
  value: unknown;
}

export interface RunQueryOptions {
  parentDocPath?: string;
  collectionId: string;
  selectFields?: string[];
  where?: StructuredQueryFilter;
  orderBy?: { field: string; direction: 'ASCENDING' | 'DESCENDING' };
  limit?: number;
}

export class FirestoreRestClient {
  readonly baseOrigin: string;
  readonly databaseId: string;
  readonly databaseResourceName: string;
  readonly documentsRoot: string;
  private readonly customFetch?: typeof fetch;

  constructor(private readonly options: FirestoreRestClientOptions) {
    this.databaseId = options.databaseId && options.databaseId.length > 0 ? options.databaseId : '(default)';
    this.baseOrigin = options.emulatorHost
      ? `http://${options.emulatorHost}/v1`
      : 'https://firestore.googleapis.com/v1';
    this.databaseResourceName = `projects/${options.projectId}/databases/${this.databaseId}`;
    this.documentsRoot = `${this.databaseResourceName}/documents`;
    this.customFetch = options.fetchImpl;
  }

  private callFetch(input: RequestInfo | URL, init?: RequestInit): Promise<Response> {
    return this.customFetch ? this.customFetch(input, init) : fetch(input, init);
  }

  private async getAuthHeaders(): Promise<Record<string, string>> {
    if (this.options.emulatorHost) {
      return {
        Authorization: 'Bearer owner',
      };
    }
    if (!this.options.googleAuth) {
      throw new Error('GoogleServiceAccountAuth is required for live Firestore requests.');
    }
    const token = await this.options.googleAuth.getAccessToken();
    return {
      Authorization: `Bearer ${token}`,
    };
  }

  private encodeDocPath(docPath: string): string {
    return docPath
      .split('/')
      .filter((s) => s.length > 0)
      .map((s) => encodeURIComponent(s))
      .join('/');
  }

  fullDocumentName(docPath: string): string {
    const clean = docPath.replace(/^\/+/, '');
    return `${this.documentsRoot}/${clean}`;
  }

  async getDocument(docPath: string): Promise<{ id: string; data: Record<string, unknown> } | null> {
    const url = `${this.baseOrigin}/${this.documentsRoot}/${this.encodeDocPath(docPath)}`;
    const headers = await this.getAuthHeaders();
    const res = await this.callFetch(url, { method: 'GET', headers });
    if (res.status === 404) {
      return null;
    }
    if (!res.ok) {
      await this.throwError(res);
    }
    const doc = (await res.json()) as FirestoreDocument;
    return {
      id: documentIdFromName(doc.name),
      data: decodeFirestoreFields(doc.fields),
    };
  }

  async commitWrite(writeOpts: CommitWriteOptions): Promise<void> {
    const url = `${this.baseOrigin}/${this.documentsRoot}:commit`;
    const headers = {
      ...(await this.getAuthHeaders()),
      'Content-Type': 'application/json',
    };

    const writeObj: Record<string, unknown> = {
      update: {
        name: this.fullDocumentName(writeOpts.docPath),
        fields: encodeFirestoreFields(writeOpts.fields),
      },
    };

    if (writeOpts.updateMaskPaths) {
      writeObj.updateMask = { fieldPaths: writeOpts.updateMaskPaths };
    }
    if (writeOpts.mustNotExist !== undefined) {
      writeObj.currentDocument = { exists: !writeOpts.mustNotExist };
    }
    if (writeOpts.serverTimestampFields && writeOpts.serverTimestampFields.length > 0) {
      writeObj.updateTransforms = writeOpts.serverTimestampFields.map((fieldPath) => ({
        fieldPath,
        setToServerValue: 'REQUEST_TIME',
      }));
    }

    const res = await this.callFetch(url, {
      method: 'POST',
      headers,
      body: JSON.stringify({ writes: [writeObj] }),
    });
    if (!res.ok) {
      await this.throwError(res);
    }
  }

  async deleteDocument(docPath: string): Promise<void> {
    const url = `${this.baseOrigin}/${this.documentsRoot}/${this.encodeDocPath(docPath)}`;
    const headers = await this.getAuthHeaders();
    const res = await this.callFetch(url, { method: 'DELETE', headers });
    if (res.status === 404) {
      return;
    }
    if (!res.ok) {
      await this.throwError(res);
    }
  }

  async runQuery(opts: RunQueryOptions): Promise<Array<{ id: string; data: Record<string, unknown> }>> {
    const parentPath = opts.parentDocPath
      ? `${this.documentsRoot}/${this.encodeDocPath(opts.parentDocPath)}`
      : this.documentsRoot;
    const url = `${this.baseOrigin}/${parentPath}:runQuery`;
    const headers = {
      ...(await this.getAuthHeaders()),
      'Content-Type': 'application/json',
    };

    const structuredQuery: Record<string, unknown> = {
      from: [{ collectionId: opts.collectionId }],
    };

    if (opts.selectFields && opts.selectFields.length > 0) {
      structuredQuery.select = {
        fields: opts.selectFields.map((fieldPath) => ({ fieldPath })),
      };
    }
    if (opts.where) {
      structuredQuery.where = {
        fieldFilter: {
          field: { fieldPath: opts.where.field },
          op: opts.where.op,
          value: encodeFirestoreValue(opts.where.value),
        },
      };
    }
    if (opts.orderBy) {
      structuredQuery.orderBy = [
        {
          field: { fieldPath: opts.orderBy.field },
          direction: opts.orderBy.direction,
        },
      ];
    }
    if (opts.limit !== undefined) {
      structuredQuery.limit = opts.limit;
    }

    const res = await this.callFetch(url, {
      method: 'POST',
      headers,
      body: JSON.stringify({ structuredQuery }),
    });
    if (!res.ok) {
      await this.throwError(res);
    }

    const rows = (await res.json()) as Array<{ document?: FirestoreDocument }>;
    const results: Array<{ id: string; data: Record<string, unknown> }> = [];
    for (const row of rows) {
      if (row.document) {
        results.push({
          id: documentIdFromName(row.document.name),
          data: decodeFirestoreFields(row.document.fields),
        });
      }
    }
    return results;
  }

  private async throwError(res: Response): Promise<never> {
    let grpcStatus: string | undefined;
    let message = `Firestore REST error (${res.status})`;
    try {
      const json = (await res.json()) as { error?: { status?: string; message?: string } };
      grpcStatus = json.error?.status;
      if (json.error?.message) {
        message = json.error.message;
      }
    } catch {
      // Ignore parse failures on error responses
    }
    throw new FirestoreRestError(res.status, grpcStatus, message);
  }
}

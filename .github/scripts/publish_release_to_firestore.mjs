import crypto from 'node:crypto';
import fs from 'node:fs';
import { pathToFileURL } from 'node:url';

export const DEFAULT_PROJECT_ID = 'gen-lang-client-0963619522';
export const DEFAULT_DATABASE_ID = 'ai-studio-android-myrimut-0077a651-6c06-46f1-8415-ce5493d9767f';
export const RELEASE_DOC_PATH = 'app_meta/release_info';
export const MAX_APK_BYTES = 524_288_000; // 500 MB cap matching firestore.rules
export const DEFAULT_RELEASE_NOTES = 'Pembaruan fitur dan peningkatan stabilitas MY RIMUT.';

const ALLOWED_UPDATE_FIELDS = Object.freeze([
  'latestVersionName',
  'latestVersionCode',
  'apkDownloadUrl',
  'webPageUrl',
  'versionJsonUrl',
  'releaseNotes',
  'publishedDate',
  'apkSizeBytes',
  'apkSizeLabel',
  'isForceUpdate',
  'isSharedToUsers',
  'sharedAtLabel',
  'updatedBy',
]);

export function formatApkSize(bytes) {
  const num = Number(bytes);
  if (!Number.isFinite(num) || num <= 0) return '';
  if (num >= 1024 * 1024) {
    return `${(num / (1024 * 1024)).toFixed(1)} MB`;
  }
  return `${Math.max(1, Math.round(num / 1024))} KB`;
}

function isSafeHttpsUrl(raw) {
  if (typeof raw !== 'string') return false;
  const clean = raw.trim();
  if (clean.length <= 10 || clean.length > 500) return false;
  try {
    const u = new URL(clean);
    return u.protocol === 'https:' && u.hostname.length > 0;
  } catch {
    return false;
  }
}

export function parseBool(raw) {
  if (typeof raw === 'boolean') return raw;
  const clean = String(raw ?? '').trim().toLowerCase();
  return clean === 'true' || clean === '1' || clean === 'yes';
}

export function parseServiceAccountJson(rawInput, expectedProjectId = DEFAULT_PROJECT_ID) {
  if (typeof rawInput !== 'string' || !rawInput.trim()) {
    throw new Error('FIREBASE_SERVICE_ACCOUNT_JSON kosong atau belum diatur di GitHub Secrets.');
  }
  let text = rawInput.replace(/^\uFEFF/, '').trim();
  if (!text.startsWith('{')) {
    try {
      const compact = text.replace(/\s+/g, '');
      text = Buffer.from(compact, 'base64').toString('utf8').trim();
    } catch {
      throw new Error('Format FIREBASE_SERVICE_ACCOUNT_JSON tidak valid (bukan JSON maupun Base64).');
    }
  }
  let parsed;
  try {
    parsed = JSON.parse(text);
  } catch {
    throw new Error('FIREBASE_SERVICE_ACCOUNT_JSON gagal diparsing sebagai JSON yang valid.');
  }
  if (!parsed || typeof parsed !== 'object') {
    throw new Error('Isi FIREBASE_SERVICE_ACCOUNT_JSON tidak valid.');
  }
  const clientEmail = typeof parsed.client_email === 'string' ? parsed.client_email.trim() : '';
  const privateKey = typeof parsed.private_key === 'string' ? parsed.private_key : '';
  const projectId = typeof parsed.project_id === 'string' ? parsed.project_id.trim() : '';
  if (!clientEmail || !clientEmail.includes('@')) {
    throw new Error('Service Account JSON tidak memiliki client_email yang valid.');
  }
  if (!privateKey.includes('BEGIN PRIVATE KEY') || !privateKey.includes('END PRIVATE KEY')) {
    throw new Error('Service Account JSON tidak memiliki private_key PEM yang valid.');
  }
  if (expectedProjectId && projectId && projectId !== expectedProjectId) {
    throw new Error(
      `project_id Service Account (${projectId}) tidak cocok dengan target proyek (${expectedProjectId}).`
    );
  }
  return {
    client_email: clientEmail,
    private_key: privateKey,
    project_id: projectId || expectedProjectId,
    token_uri:
      typeof parsed.token_uri === 'string' && parsed.token_uri.startsWith('https://')
        ? parsed.token_uri
        : 'https://oauth2.googleapis.com/token',
  };
}

export function verifyReleaseAsset({
  releaseJson,
  expectedApkName,
  expectedSizeBytes,
  expectedTagName,
  expectedRepoFull,
}) {
  if (!releaseJson || typeof releaseJson !== 'object') {
    throw new Error('Respons metadata GitHub Release tidak valid.');
  }
  const tagName = String(releaseJson.tagName || '').trim();
  if (tagName !== expectedTagName) {
    throw new Error(`Tag GitHub Release (${tagName}) tidak cocok dengan target (${expectedTagName}).`);
  }
  const assets = Array.isArray(releaseJson.assets) ? releaseJson.assets : [];
  const asset = assets.find((a) => a && a.name === expectedApkName);
  if (!asset) {
    throw new Error(`Aset APK '${expectedApkName}' tidak ditemukan pada GitHub Release ${expectedTagName}.`);
  }
  if (asset.state && String(asset.state).toLowerCase() !== 'uploaded') {
    throw new Error(`Aset APK '${expectedApkName}' belum selesai diunggah (state=${asset.state}).`);
  }
  const assetSize = Number(asset.size);
  const expectedSize = Number(expectedSizeBytes);
  if (!Number.isInteger(assetSize) || assetSize <= 0 || assetSize > MAX_APK_BYTES) {
    throw new Error(`Ukuran aset APK pada GitHub Release tidak valid (${asset.size}).`);
  }
  if (Number.isInteger(expectedSize) && expectedSize > 0 && assetSize !== expectedSize) {
    throw new Error(
      `Ukuran aset APK di GitHub Release (${assetSize} byte) tidak cocok dengan APK lokal (${expectedSize} byte).`
    );
  }
  const downloadUrl = String(asset.url || asset.browser_download_url || '').trim();
  const expectedPrefix = `https://github.com/${expectedRepoFull}/releases/download/${expectedTagName}/${expectedApkName}`;
  if (!isSafeHttpsUrl(downloadUrl) || !downloadUrl.startsWith(expectedPrefix)) {
    throw new Error(
      `URL download aset tidak sesuai dengan rilis terbaru yang diharapkan (${expectedPrefix}).`
    );
  }
  const publishedRaw = String(releaseJson.publishedAt || releaseJson.updatedAt || '').trim();
  const publishedDate = /^\d{4}-\d{2}-\d{2}/.test(publishedRaw)
    ? publishedRaw.slice(0, 10)
    : new Date().toISOString().slice(0, 10);

  return {
    downloadUrl,
    assetSizeBytes: assetSize,
    apkSizeLabel: formatApkSize(assetSize),
    publishedDate,
    releaseBody: typeof releaseJson.body === 'string' ? releaseJson.body.trim() : '',
  };
}

export function parseFirestoreReleaseDoc(docJson) {
  if (!docJson || typeof docJson !== 'object' || !docJson.fields) return null;
  const f = docJson.fields;
  const str = (k) => (f[k]?.stringValue !== undefined ? String(f[k].stringValue) : '');
  const intVal = (k) =>
    f[k]?.integerValue !== undefined ? Number.parseInt(String(f[k].integerValue), 10) : 0;
  const boolVal = (k) => Boolean(f[k]?.booleanValue);
  return {
    latestVersionName: str('latestVersionName'),
    latestVersionCode: intVal('latestVersionCode'),
    apkDownloadUrl: str('apkDownloadUrl'),
    webPageUrl: str('webPageUrl'),
    versionJsonUrl: str('versionJsonUrl'),
    releaseNotes: str('releaseNotes'),
    publishedDate: str('publishedDate'),
    apkSizeBytes: intVal('apkSizeBytes'),
    apkSizeLabel: str('apkSizeLabel'),
    isForceUpdate: boolVal('isForceUpdate'),
    isSharedToUsers: boolVal('isSharedToUsers'),
    sharedAtLabel: str('sharedAtLabel'),
    updatedBy: str('updatedBy'),
  };
}

export function resolveReleaseConfig({ existingDoc, metadata }) {
  const versionName = String(metadata.versionName || '').trim().slice(0, 40);
  const versionCode = Number(metadata.versionCode);
  const apkDownloadUrl = String(metadata.apkDownloadUrl || '').trim();
  const webPageUrl = String(metadata.webPageUrl || '').trim().slice(0, 500);
  const versionJsonUrl = String(metadata.versionJsonUrl || '').trim().slice(0, 500);
  const releaseNotes = String(metadata.releaseNotes || DEFAULT_RELEASE_NOTES).trim().slice(0, 2000);
  const publishedDate = String(metadata.publishedDate || new Date().toISOString().slice(0, 10))
    .trim()
    .slice(0, 30);
  const apkSizeBytes = Number(metadata.apkSizeBytes ?? 0);
  const apkSizeLabel = String(metadata.apkSizeLabel || formatApkSize(apkSizeBytes)).trim().slice(0, 30);
  const isForceUpdate = parseBool(metadata.isForceUpdate);
  const updatedBy = String(metadata.updatedBy || 'GitHub Actions CI').trim().slice(0, 120);

  if (!versionName) throw new Error('latestVersionName tidak boleh kosong.');
  if (!Number.isInteger(versionCode) || versionCode < 1 || versionCode > 999_999) {
    throw new Error(`latestVersionCode tidak valid (${metadata.versionCode}).`);
  }
  if (!isSafeHttpsUrl(apkDownloadUrl)) {
    throw new Error('apkDownloadUrl harus berupa tautan HTTPS yang valid.');
  }
  if (webPageUrl && !isSafeHttpsUrl(webPageUrl)) {
    throw new Error('webPageUrl harus berupa tautan HTTPS yang valid.');
  }
  if (versionJsonUrl && !isSafeHttpsUrl(versionJsonUrl)) {
    throw new Error('versionJsonUrl harus berupa tautan HTTPS yang valid.');
  }
  if (!Number.isInteger(apkSizeBytes) || apkSizeBytes <= 0 || apkSizeBytes > MAX_APK_BYTES) {
    throw new Error(`apkSizeBytes tidak valid (${metadata.apkSizeBytes}).`);
  }

  const existingCode = existingDoc?.latestVersionCode || 0;
  if (existingCode > 0 && versionCode < existingCode) {
    throw new Error(
      `Ditolak: versionCode rilis (${versionCode}) lebih kecil dari versi aktif di Firestore (${existingCode}).`
    );
  }

  // Confirmed policy: new versions ALWAYS start as draft (isSharedToUsers = false).
  // Re-running the same version preserves Admin's publish decision idempotently.
  const isSameVersion = existingDoc && existingCode === versionCode;
  const isSharedToUsers = isSameVersion ? Boolean(existingDoc.isSharedToUsers) : false;
  const sharedAtLabel =
    isSameVersion && existingDoc.isSharedToUsers
      ? String(existingDoc.sharedAtLabel || '').slice(0, 40)
      : '';

  return {
    latestVersionName: versionName,
    latestVersionCode: versionCode,
    apkDownloadUrl,
    webPageUrl,
    versionJsonUrl,
    releaseNotes,
    publishedDate,
    apkSizeBytes,
    apkSizeLabel,
    isForceUpdate,
    isSharedToUsers,
    sharedAtLabel,
    updatedBy,
  };
}

export function buildFirestoreDocumentPath(projectId, databaseId) {
  if (!projectId || !databaseId) {
    throw new Error('projectId dan databaseId wajib diisi.');
  }
  if (databaseId === '(default)') {
    throw new Error('Database ID tidak boleh (default); gunakan database bernama khusus proyek MY RIMUT.');
  }
  return `projects/${projectId}/databases/${databaseId}/documents/${RELEASE_DOC_PATH}`;
}

export function buildFirestoreCommitBody({ projectId, databaseId, config }) {
  const docName = buildFirestoreDocumentPath(projectId, databaseId);
  const fields = {
    latestVersionName: { stringValue: config.latestVersionName },
    latestVersionCode: { integerValue: String(config.latestVersionCode) },
    apkDownloadUrl: { stringValue: config.apkDownloadUrl },
    webPageUrl: { stringValue: config.webPageUrl },
    versionJsonUrl: { stringValue: config.versionJsonUrl },
    releaseNotes: { stringValue: config.releaseNotes },
    publishedDate: { stringValue: config.publishedDate },
    apkSizeBytes: { integerValue: String(config.apkSizeBytes) },
    apkSizeLabel: { stringValue: config.apkSizeLabel },
    isForceUpdate: { booleanValue: Boolean(config.isForceUpdate) },
    isSharedToUsers: { booleanValue: Boolean(config.isSharedToUsers) },
    sharedAtLabel: { stringValue: config.sharedAtLabel },
    updatedBy: { stringValue: config.updatedBy },
  };
  return {
    writes: [
      {
        update: {
          name: docName,
          fields,
        },
        updateMask: {
          fieldPaths: [...ALLOWED_UPDATE_FIELDS],
        },
        updateTransforms: [
          {
            fieldPath: 'updatedAt',
            setToServerValue: 'REQUEST_TIME',
          },
        ],
      },
    ],
  };
}

function base64UrlEncode(input) {
  return Buffer.from(input)
    .toString('base64')
    .replace(/\+/g, '-')
    .replace(/\//g, '_')
    .replace(/=+$/g, '');
}

export function createServiceAccountJwt(serviceAccount, nowSec = Math.floor(Date.now() / 1000)) {
  const header = base64UrlEncode(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const payload = base64UrlEncode(
    JSON.stringify({
      iss: serviceAccount.client_email,
      scope: 'https://www.googleapis.com/auth/datastore',
      aud: serviceAccount.token_uri,
      iat: nowSec,
      exp: nowSec + 300,
    })
  );
  const signingInput = `${header}.${payload}`;
  const signer = crypto.createSign('RSA-SHA256');
  signer.update(signingInput);
  signer.end();
  const signature = base64UrlEncode(signer.sign(serviceAccount.private_key));
  return `${signingInput}.${signature}`;
}

export async function fetchOAuthAccessToken(serviceAccount, fetchImpl = fetch) {
  const assertion = createServiceAccountJwt(serviceAccount);
  const body = new URLSearchParams({
    grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
    assertion,
  });
  const resp = await fetchImpl(serviceAccount.token_uri, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: body.toString(),
  });
  if (!resp.ok) {
    throw new Error(`Gagal memperoleh token akses OAuth2 Google (HTTP ${resp.status}).`);
  }
  const data = await resp.json();
  if (!data || typeof data.access_token !== 'string' || !data.access_token) {
    throw new Error('Respons OAuth2 Google tidak mengembalikan access_token yang valid.');
  }
  return data.access_token;
}

export async function publishReleaseToFirestore({
  serviceAccountRaw,
  projectId = DEFAULT_PROJECT_ID,
  databaseId = DEFAULT_DATABASE_ID,
  metadata,
  fetchImpl = fetch,
}) {
  const serviceAccount = parseServiceAccountJson(serviceAccountRaw, projectId);
  const docPath = buildFirestoreDocumentPath(projectId, databaseId);
  const docUrl = `https://firestore.googleapis.com/v1/${docPath}`;
  const commitUrl = `https://firestore.googleapis.com/v1/projects/${projectId}/databases/${databaseId}/documents:commit`;

  const accessToken = await fetchOAuthAccessToken(serviceAccount, fetchImpl);
  const authHeaders = {
    Authorization: `Bearer ${accessToken}`,
    'Content-Type': 'application/json',
  };

  let existingDoc = null;
  const getResp = await fetchImpl(docUrl, { method: 'GET', headers: authHeaders });
  if (getResp.status === 200) {
    existingDoc = parseFirestoreReleaseDoc(await getResp.json());
  } else if (getResp.status !== 404) {
    throw new Error(`Gagal membaca dokumen rilis Firestore saat ini (HTTP ${getResp.status}).`);
  }

  const finalConfig = resolveReleaseConfig({ existingDoc, metadata });
  const commitBody = buildFirestoreCommitBody({ projectId, databaseId, config: finalConfig });
  const commitResp = await fetchImpl(commitUrl, {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify(commitBody),
  });
  if (!commitResp.ok) {
    throw new Error(`Gagal memperbarui dokumen rilis Firestore (HTTP ${commitResp.status}).`);
  }
  return finalConfig;
}

function runCli() {
  const mode = process.argv[2] || '';
  if (mode === '--verify-asset') {
    const releaseJson = JSON.parse(fs.readFileSync(process.env.GH_RELEASE_JSON_PATH, 'utf8'));
    const verified = verifyReleaseAsset({
      releaseJson,
      expectedApkName: process.env.APK_NAME,
      expectedSizeBytes: Number(process.env.APK_SIZE_BYTES),
      expectedTagName: process.env.TAG_NAME,
      expectedRepoFull: process.env.REPO_FULL,
    });
    fs.writeFileSync(
      process.env.VERIFIED_RELEASE_PATH || '/tmp/verified_release.json',
      JSON.stringify(verified, null, 2) + '\n',
      'utf8'
    );
    if (process.env.GITHUB_OUTPUT) {
      fs.appendFileSync(
        process.env.GITHUB_OUTPUT,
        [
          `download_url=${verified.downloadUrl}`,
          `apk_size_bytes=${verified.assetSizeBytes}`,
          `apk_size_label=${verified.apkSizeLabel}`,
          `published_date=${verified.publishedDate}`,
          '',
        ].join('\n'),
        'utf8'
      );
    }
    console.log(
      `Verified GitHub Release asset: ${process.env.APK_NAME} (${verified.apkSizeLabel}, ${verified.assetSizeBytes} bytes)`
    );
    return;
  }

  if (mode === '--publish') {
    const projectId = (process.env.FIREBASE_PROJECT_ID || DEFAULT_PROJECT_ID).trim();
    const databaseId = (process.env.FIREBASE_DATABASE_ID || DEFAULT_DATABASE_ID).trim();
    const metadata = JSON.parse(fs.readFileSync(process.env.RELEASE_METADATA_PATH, 'utf8'));
    publishReleaseToFirestore({
      serviceAccountRaw: process.env.FIREBASE_SERVICE_ACCOUNT_JSON || '',
      projectId,
      databaseId,
      metadata,
    })
      .then((saved) => {
        console.log(
          `Firestore updated (${RELEASE_DOC_PATH}): v${saved.latestVersionName} (code ${saved.latestVersionCode}), ` +
            `size=${saved.apkSizeLabel}, force=${saved.isForceUpdate}, shared=${saved.isSharedToUsers}`
        );
      })
      .catch((err) => {
        console.error(`::error::${err.message}`);
        process.exit(1);
      });
    return;
  }

  console.error('Usage: node publish_release_to_firestore.mjs [--verify-asset | --publish]');
  process.exit(1);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  runCli();
}

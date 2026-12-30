import test from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import {
  DEFAULT_DATABASE_ID,
  DEFAULT_PROJECT_ID,
  RELEASE_DOC_PATH,
  buildFirestoreCommitBody,
  buildFirestoreDocumentPath,
  formatApkSize,
  parseFirestoreReleaseDoc,
  parseServiceAccountJson,
  publishReleaseToFirestore,
  resolveReleaseConfig,
  verifyReleaseAsset,
} from './publish_release_to_firestore.mjs';

const TEST_KEY_PAIR = crypto.generateKeyPairSync('rsa', { modulusLength: 2048 });
const TEST_PRIVATE_KEY = TEST_KEY_PAIR.privateKey.export({ type: 'pkcs8', format: 'pem' }).toString();
const TEST_SA_JSON = JSON.stringify({
  type: 'service_account',
  project_id: DEFAULT_PROJECT_ID,
  client_email: `ci-release@${DEFAULT_PROJECT_ID}.iam.gserviceaccount.com`,
  private_key: TEST_PRIVATE_KEY,
  token_uri: 'https://oauth2.googleapis.com/token',
});

const SAMPLE_RELEASE_JSON = {
  tagName: 'v1.2.0',
  publishedAt: '2026-12-30T03:00:00Z',
  body: 'Perbaikan tampilan dan optimasi performa.',
  assets: [
    {
      name: 'MY-RIMUT-v1.2.0.apk',
      size: 29779558,
      state: 'uploaded',
      url: 'https://github.com/riyadlulmuttaqien7901-sudo/MY-RIMUT/releases/download/v1.2.0/MY-RIMUT-v1.2.0.apk',
    },
  ],
};

test('formatApkSize formats megabytes and kilobytes cleanly', () => {
  assert.equal(formatApkSize(29779558), '28.4 MB');
  assert.equal(formatApkSize(512000), '500 KB');
  assert.equal(formatApkSize(0), '');
});

test('parseServiceAccountJson supports raw JSON and base64 and validates project', () => {
  const fromRaw = parseServiceAccountJson(TEST_SA_JSON, DEFAULT_PROJECT_ID);
  assert.equal(fromRaw.project_id, DEFAULT_PROJECT_ID);

  const fromB64 = parseServiceAccountJson(
    Buffer.from(TEST_SA_JSON, 'utf8').toString('base64'),
    DEFAULT_PROJECT_ID
  );
  assert.equal(fromB64.client_email, fromRaw.client_email);

  assert.throws(
    () => parseServiceAccountJson(TEST_SA_JSON, 'other-project-id'),
    /tidak cocok/
  );
  assert.throws(() => parseServiceAccountJson(''), /kosong/);
  assert.throws(
    () => parseServiceAccountJson('not-valid-json-secret'),
    (err) => !err.message.includes('not-valid-json-secret')
  );
});

test('verifyReleaseAsset accepts fresh matching asset and rejects stale/mismatched assets', () => {
  const ok = verifyReleaseAsset({
    releaseJson: SAMPLE_RELEASE_JSON,
    expectedApkName: 'MY-RIMUT-v1.2.0.apk',
    expectedSizeBytes: 29779558,
    expectedTagName: 'v1.2.0',
    expectedRepoFull: 'riyadlulmuttaqien7901-sudo/MY-RIMUT',
  });
  assert.equal(ok.assetSizeBytes, 29779558);
  assert.equal(ok.apkSizeLabel, '28.4 MB');
  assert.equal(ok.publishedDate, '2026-12-30');

  // Reject stale tag URL
  assert.throws(
    () =>
      verifyReleaseAsset({
        releaseJson: {
          ...SAMPLE_RELEASE_JSON,
          assets: [
            {
              ...SAMPLE_RELEASE_JSON.assets[0],
              url: 'https://github.com/riyadlulmuttaqien7901-sudo/MY-RIMUT/releases/download/v1.0.0/MY-RIMUT-v1.2.0.apk',
            },
          ],
        },
        expectedApkName: 'MY-RIMUT-v1.2.0.apk',
        expectedSizeBytes: 29779558,
        expectedTagName: 'v1.2.0',
        expectedRepoFull: 'riyadlulmuttaqien7901-sudo/MY-RIMUT',
      }),
    /URL download/
  );

  // Reject size mismatch
  assert.throws(
    () =>
      verifyReleaseAsset({
        releaseJson: SAMPLE_RELEASE_JSON,
        expectedApkName: 'MY-RIMUT-v1.2.0.apk',
        expectedSizeBytes: 111111,
        expectedTagName: 'v1.2.0',
        expectedRepoFull: 'riyadlulmuttaqien7901-sudo/MY-RIMUT',
      }),
    /tidak cocok/
  );
});

test('resolveReleaseConfig saves new version as draft and preserves Admin share on same-version rerun', () => {
  const meta = {
    versionName: '1.2.0',
    versionCode: 10,
    apkDownloadUrl: SAMPLE_RELEASE_JSON.assets[0].url,
    webPageUrl: 'https://riyadlulmuttaqien7901-sudo.github.io/MY-RIMUT/',
    versionJsonUrl: 'https://riyadlulmuttaqien7901-sudo.github.io/MY-RIMUT/version.json',
    releaseNotes: 'Rilis baru',
    publishedDate: '2026-12-30',
    apkSizeBytes: 29779558,
    isForceUpdate: true,
    updatedBy: 'GitHub Actions CI',
  };

  // New version over older shared release -> ALWAYS draft
  const draft = resolveReleaseConfig({
    existingDoc: { latestVersionCode: 9, isSharedToUsers: true, sharedAtLabel: '29/12/2026 10:00' },
    metadata: meta,
  });
  assert.equal(draft.isSharedToUsers, false);
  assert.equal(draft.sharedAtLabel, '');
  assert.equal(draft.isForceUpdate, true);
  assert.equal(draft.apkSizeLabel, '28.4 MB');

  // Re-run of same version already shared by Admin -> preserve share status idempotently
  const rerun = resolveReleaseConfig({
    existingDoc: { latestVersionCode: 10, isSharedToUsers: true, sharedAtLabel: '30/12/2026 09:00' },
    metadata: meta,
  });
  assert.equal(rerun.isSharedToUsers, true);
  assert.equal(rerun.sharedAtLabel, '30/12/2026 09:00');

  // Older version over newer Firestore release -> rejected
  assert.throws(
    () =>
      resolveReleaseConfig({
        existingDoc: { latestVersionCode: 12, isSharedToUsers: false },
        metadata: meta,
      }),
    /lebih kecil/
  );
});

test('buildFirestoreCommitBody targets named database with strict allowlisted fields and SERVER_TIMESTAMP', () => {
  assert.throws(() => buildFirestoreDocumentPath(DEFAULT_PROJECT_ID, '(default)'), /default/);
  const cfg = resolveReleaseConfig({
    existingDoc: null,
    metadata: {
      versionName: '1.2.0',
      versionCode: 10,
      apkDownloadUrl: SAMPLE_RELEASE_JSON.assets[0].url,
      webPageUrl: 'https://riyadlulmuttaqien7901-sudo.github.io/MY-RIMUT/',
      versionJsonUrl: 'https://riyadlulmuttaqien7901-sudo.github.io/MY-RIMUT/version.json',
      releaseNotes: 'Catatan rilis',
      publishedDate: '2026-12-30',
      apkSizeBytes: 29779558,
      isForceUpdate: false,
    },
  });
  const body = buildFirestoreCommitBody({
    projectId: DEFAULT_PROJECT_ID,
    databaseId: DEFAULT_DATABASE_ID,
    config: cfg,
  });
  assert.equal(body.writes.length, 1);
  const w = body.writes[0];
  assert.equal(
    w.update.name,
    `projects/${DEFAULT_PROJECT_ID}/databases/${DEFAULT_DATABASE_ID}/documents/${RELEASE_DOC_PATH}`
  );
  assert.equal(w.updateTransforms[0].fieldPath, 'updatedAt');
  assert.equal(w.updateTransforms[0].setToServerValue, 'REQUEST_TIME');
  assert.deepEqual(Object.keys(w.update.fields).sort(), [...w.updateMask.fieldPaths].sort());
});

test('publishReleaseToFirestore performs idempotent OAuth2 GET + commit flow without leaking secrets', async () => {
  const calls = [];
  const fakeFetch = async (url, init = {}) => {
    calls.push({ url, method: init.method || 'GET', body: init.body });
    if (url.includes('oauth2.googleapis.com/token')) {
      return {
        ok: true,
        status: 200,
        json: async () => ({ access_token: 'ephemeral-test-token' }),
      };
    }
    if (init.method === 'GET') {
      return {
        ok: true,
        status: 200,
        json: async () => ({
          fields: {
            latestVersionName: { stringValue: '1.1.0' },
            latestVersionCode: { integerValue: '9' },
            isSharedToUsers: { booleanValue: true },
            sharedAtLabel: { stringValue: '28/12/2026 08:00' },
          },
        }),
      };
    }
    return {
      ok: true,
      status: 200,
      json: async () => ({ writeResults: [{}] }),
    };
  };

  const saved = await publishReleaseToFirestore({
    serviceAccountRaw: TEST_SA_JSON,
    projectId: DEFAULT_PROJECT_ID,
    databaseId: DEFAULT_DATABASE_ID,
    metadata: {
      versionName: '1.2.0',
      versionCode: 10,
      apkDownloadUrl: SAMPLE_RELEASE_JSON.assets[0].url,
      webPageUrl: 'https://riyadlulmuttaqien7901-sudo.github.io/MY-RIMUT/',
      versionJsonUrl: 'https://riyadlulmuttaqien7901-sudo.github.io/MY-RIMUT/version.json',
      releaseNotes: 'Rilis v1.2.0',
      publishedDate: '2026-12-30',
      apkSizeBytes: 29779558,
      isForceUpdate: false,
      updatedBy: 'GitHub Actions CI',
    },
    fetchImpl: fakeFetch,
  });

  assert.equal(saved.isSharedToUsers, false);
  assert.equal(calls.length, 3);
  assert.ok(calls[1].url.includes(DEFAULT_DATABASE_ID));
  assert.ok(calls[2].url.endsWith(':commit'));
  const parsedDoc = parseFirestoreReleaseDoc(JSON.parse(calls[2].body).writes[0].update);
  assert.equal(parsedDoc.latestVersionCode, 10);
  assert.equal(parsedDoc.apkSizeBytes, 29779558);
});

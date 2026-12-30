const { test, before, after, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require("@firebase/rules-unit-testing");
const {
  doc,
  getDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  getDocs,
  query,
  where,
  writeBatch,
} = require("firebase/firestore");

const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const DATABASE_ID = "ai-studio-android-myrimut-0077a651-6c06-46f1-8415-ce5493d9767f";
const SUPER_ADMIN_EMAIL = "riyadlulmuttaqien7901@gmail.com";
const SUPER_ADMIN_UID = "super_admin_uid";
const WALI_UID = "wali_user_uid";
const ALUMNI_UID = "alumni_user_uid";
const USTAZ_UID = "ustaz_user_uid";
const ADMIN_REQ_UID = "admin_req_uid";
const OTHER_UID = "other_user_uid";

const pastNow = () => new Date(Date.now() - 1000);

const makeUserPayload = (uid, email, roleCode, status, extra = {}) => ({
  uid,
  fullName: "Pengguna Tes",
  email,
  phone: "081234567890",
  phoneNormalized: "6281234567890",
  roleCode,
  status,
  linkedSantriNis: "",
  linkedSantriNames: "",
  approvalNote: "",
  approvedBy: "",
  authProvider: "google.com",
  createdAt: pastNow(),
  updatedAt: pastNow(),
  ...extra,
});

const makeAlumniPayload = (userId, extra = {}) => ({
  userId,
  nis: "RM-ALM-ABC123",
  namaLengkap: "Alumni Tes",
  jenisKelamin: "L",
  tahunMasuk: "2018",
  tahunLulus: "2024",
  angkatan: "Angkatan 2024",
  kelasTerakhir: "Ulya A",
  pekerjaan: "Guru",
  instansi: "Pondok",
  kotaDomisili: "Tasikmalaya",
  pesanTestimoni: "Barakallah.",
  visibility: "ALUMNI_NETWORK",
  verified: true,
  createdAt: pastNow(),
  updatedAt: pastNow(),
  ...extra,
});

let testEnv;

function getSuperAdminDb() {
  return testEnv
    .authenticatedContext(SUPER_ADMIN_UID, {
      email: SUPER_ADMIN_EMAIL,
      email_verified: true,
    })
    .firestore(DATABASE_ID);
}

function getUserDb(uid, email = `${uid}@gmail.com`, emailVerified = true) {
  return testEnv
    .authenticatedContext(uid, {
      email,
      email_verified: emailVerified,
    })
    .firestore(DATABASE_ID);
}

function getAnonDb() {
  return testEnv.unauthenticatedContext().firestore(DATABASE_ID);
}

before(async () => {
  const rules = fs.readFileSync("firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: "127.0.0.1",
      port: 8085,
    },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

test("unauthenticated users are denied across all collections", async () => {
  const db = getAnonDb();
  await assertFails(getDoc(doc(db, "users", WALI_UID)));
  await assertFails(getDocs(collection(db, "users")));
  await assertFails(getDoc(doc(db, "admins", SUPER_ADMIN_UID)));
  await assertFails(getDoc(doc(db, "alumni_cloud", ALUMNI_UID)));
  await assertFails(getDoc(doc(db, "santri_lookup", "RM001")));
  await assertFails(getDoc(doc(db, "wali_phone_index", "6281234567890")));
  await assertFails(getDoc(doc(db, "app_meta", "config")));
  await assertFails(
    setDoc(doc(db, "cloud_audit_logs", "log_1"), {
      actorUid: "anon",
      actorName: "Anon",
      actorRole: "ANON",
      modul: "Test",
      aksi: "TEST",
      detail: "Unauthorized",
      createdAt: pastNow(),
    })
  );
});

test("verified bootstrap Super Admin can initialize admin marker, profile, and app_meta; unverified spoof is denied", async () => {
  const adminDb = getSuperAdminDb();
  await assertSucceeds(
    setDoc(doc(adminDb, "admins", SUPER_ADMIN_UID), {
      uid: SUPER_ADMIN_UID,
      email: SUPER_ADMIN_EMAIL,
      createdAt: pastNow(),
    })
  );
  await assertSucceeds(
    setDoc(
      doc(adminDb, "users", SUPER_ADMIN_UID),
      makeUserPayload(SUPER_ADMIN_UID, SUPER_ADMIN_EMAIL, "SUPER_ADMIN", "APPROVED")
    )
  );
  await assertSucceeds(
    setDoc(doc(adminDb, "app_meta", "config"), {
      developerEmail: SUPER_ADMIN_EMAIL,
      projectId: PROJECT_ID,
      databaseId: DATABASE_ID,
      appName: "MY RIMUT",
      syncNote: "Synced",
      updatedAt: pastNow(),
    })
  );

  // Unverified email spoofing the Super Admin address must fail
  const spoofDb = getUserDb("spoof_uid", SUPER_ADMIN_EMAIL, false);
  await assertFails(
    setDoc(doc(spoofDb, "admins", "spoof_uid"), {
      uid: "spoof_uid",
      email: SUPER_ADMIN_EMAIL,
      createdAt: pastNow(),
    })
  );
  await assertFails(
    setDoc(
      doc(spoofDb, "users", "spoof_uid"),
      makeUserPayload("spoof_uid", SUPER_ADMIN_EMAIL, "SUPER_ADMIN", "APPROVED")
    )
  );
});

test("WALI_SANTRI and ALUMNI self-register as APPROVED; ADMIN/PIMPINAN/USTAZ must start as PENDING", async () => {
  const waliDb = getUserDb(WALI_UID);
  await assertSucceeds(
    setDoc(
      doc(waliDb, "users", WALI_UID),
      makeUserPayload(WALI_UID, "wali@gmail.com", "WALI_SANTRI", "APPROVED")
    )
  );

  const alumniDb = getUserDb(ALUMNI_UID);
  await assertSucceeds(
    setDoc(
      doc(alumniDb, "users", ALUMNI_UID),
      makeUserPayload(ALUMNI_UID, "alumni@gmail.com", "ALUMNI", "APPROVED")
    )
  );

  const ustazDb = getUserDb(USTAZ_UID);
  await assertFails(
    setDoc(
      doc(ustazDb, "users", USTAZ_UID),
      makeUserPayload(USTAZ_UID, "ustaz@gmail.com", "USTAZ", "APPROVED")
    )
  );
  await assertSucceeds(
    setDoc(
      doc(ustazDb, "users", USTAZ_UID),
      makeUserPayload(USTAZ_UID, "ustaz@gmail.com", "USTAZ", "PENDING")
    )
  );

  const adminReqDb = getUserDb(ADMIN_REQ_UID);
  await assertFails(
    setDoc(
      doc(adminReqDb, "users", ADMIN_REQ_UID),
      makeUserPayload(ADMIN_REQ_UID, "adm@gmail.com", "ADMIN", "APPROVED")
    )
  );
  await assertSucceeds(
    setDoc(
      doc(adminReqDb, "users", ADMIN_REQ_UID),
      makeUserPayload(ADMIN_REQ_UID, "adm@gmail.com", "ADMIN", "PENDING")
    )
  );
  await assertFails(
    setDoc(
      doc(getUserDb("pimpinan_uid"), "users", "pimpinan_uid"),
      makeUserPayload("pimpinan_uid", "pimp@gmail.com", "PIMPINAN", "APPROVED")
    )
  );
});

test("cross-user access and self role/status escalation are denied; Super Admin can list & approve", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    await setDoc(
      doc(db, "users", WALI_UID),
      makeUserPayload(WALI_UID, "wali@gmail.com", "WALI_SANTRI", "APPROVED")
    );
    await setDoc(
      doc(db, "users", USTAZ_UID),
      makeUserPayload(USTAZ_UID, "ustaz@gmail.com", "USTAZ", "PENDING")
    );
  });

  const otherDb = getUserDb(OTHER_UID);
  await assertFails(getDoc(doc(otherDb, "users", WALI_UID)));
  await assertFails(getDocs(collection(otherDb, "users")));

  const ustazDb = getUserDb(USTAZ_UID);
  await assertFails(
    updateDoc(doc(ustazDb, "users", USTAZ_UID), {
      status: "APPROVED",
      updatedAt: pastNow(),
    })
  );
  await assertFails(
    updateDoc(doc(ustazDb, "users", USTAZ_UID), {
      roleCode: "SUPER_ADMIN",
      updatedAt: pastNow(),
    })
  );

  // Own contact update allowed without role/status change
  const waliDb = getUserDb(WALI_UID);
  await assertSucceeds(
    updateDoc(doc(waliDb, "users", WALI_UID), {
      phone: "089999999999",
      phoneNormalized: "6289999999999",
      updatedAt: pastNow(),
    })
  );

  // Super Admin can list and approve pending Ustaz
  const adminDb = getSuperAdminDb();
  const snap = await assertSucceeds(getDocs(collection(adminDb, "users")));
  assert.equal(snap.size, 2);
  await assertSucceeds(
    updateDoc(doc(adminDb, "users", USTAZ_UID), {
      status: "APPROVED",
      approvedBy: SUPER_ADMIN_EMAIL,
      approvalNote: "Disetujui",
      updatedAt: pastNow(),
    })
  );
});

test("alumni_cloud allows auto-creation only for ALUMNI role and filtered directory queries", async () => {
  const alumniDb = getUserDb(ALUMNI_UID);
  const batch = writeBatch(alumniDb);
  batch.set(
    doc(alumniDb, "users", ALUMNI_UID),
    makeUserPayload(ALUMNI_UID, "alumni@gmail.com", "ALUMNI", "APPROVED")
  );
  batch.set(doc(alumniDb, "alumni_cloud", ALUMNI_UID), makeAlumniPayload(ALUMNI_UID));
  await assertSucceeds(batch.commit());

  // Non-alumni cannot create alumni_cloud entry
  const waliDb = getUserDb(WALI_UID);
  await assertSucceeds(
    setDoc(
      doc(waliDb, "users", WALI_UID),
      makeUserPayload(WALI_UID, "wali@gmail.com", "WALI_SANTRI", "APPROVED")
    )
  );
  await assertFails(
    setDoc(doc(waliDb, "alumni_cloud", WALI_UID), makeAlumniPayload(WALI_UID))
  );

  // Filtered directory query succeeds; unfiltered list fails
  const dirSnap = await assertSucceeds(
    getDocs(
      query(
        collection(waliDb, "alumni_cloud"),
        where("visibility", "==", "ALUMNI_NETWORK")
      )
    )
  );
  assert.equal(dirSnap.size, 1);
  await assertFails(getDocs(collection(waliDb, "alumni_cloud")));

  // Alumni updates own profile
  await assertSucceeds(
    updateDoc(doc(alumniDb, "alumni_cloud", ALUMNI_UID), {
      pekerjaan: "Dosen",
      updatedAt: pastNow(),
    })
  );
});

test("santri_lookup and wali_phone_index restrict writes to Super Admin while allowing direct get for signed-in users", async () => {
  const adminDb = getSuperAdminDb();
  const waliDb = getUserDb(WALI_UID);

  const santriData = {
    ownerId: SUPER_ADMIN_UID,
    nis: "RM2024001",
    namaLengkap: "Ahmad Fauzan",
    kelas: "Wustha A",
    kelompokKajian: "Fiqih",
    ustazPengampuNama: "Ust. Hasan",
    waliPhoneNormalized: "6281234567890",
    status: "Aktif",
    updatedAt: pastNow(),
  };

  await assertFails(setDoc(doc(waliDb, "santri_lookup", "RM2024001"), santriData));
  await assertSucceeds(setDoc(doc(adminDb, "santri_lookup", "RM2024001"), santriData));
  await assertSucceeds(getDoc(doc(waliDb, "santri_lookup", "RM2024001")));
  await assertFails(getDocs(collection(waliDb, "santri_lookup")));

  const phoneIdx = {
    ownerId: SUPER_ADMIN_UID,
    phoneNormalized: "6281234567890",
    santriNisList: ["RM2024001"],
    santriNamesList: ["Ahmad Fauzan"],
    updatedAt: pastNow(),
  };
  await assertFails(setDoc(doc(waliDb, "wali_phone_index", "6281234567890"), phoneIdx));
  await assertSucceeds(setDoc(doc(adminDb, "wali_phone_index", "6281234567890"), phoneIdx));
  await assertSucceeds(getDoc(doc(waliDb, "wali_phone_index", "6281234567890")));
  await assertFails(getDocs(collection(waliDb, "wali_phone_index")));
});

test("cloud_audit_logs are append-only and readable only by Super Admin; app_meta read-only for users", async () => {
  const waliDb = getUserDb(WALI_UID);
  const adminDb = getSuperAdminDb();

  await assertSucceeds(
    setDoc(doc(waliDb, "cloud_audit_logs", "log_1"), {
      actorUid: WALI_UID,
      actorName: "Wali Tes",
      actorRole: "WALI_SANTRI",
      modul: "Registrasi",
      aksi: "REGISTER",
      detail: "Daftar baru",
      createdAt: pastNow(),
    })
  );
  await assertFails(
    setDoc(doc(waliDb, "cloud_audit_logs", "log_spoof"), {
      actorUid: SUPER_ADMIN_UID,
      actorName: "Spoof",
      actorRole: "SUPER_ADMIN",
      modul: "Registrasi",
      aksi: "REGISTER",
      detail: "Spoofed",
      createdAt: pastNow(),
    })
  );
  await assertFails(
    updateDoc(doc(adminDb, "cloud_audit_logs", "log_1"), { detail: "Tampered" })
  );
  await assertFails(deleteDoc(doc(waliDb, "cloud_audit_logs", "log_1")));
  await assertSucceeds(deleteDoc(doc(adminDb, "cloud_audit_logs", "log_1")));
  await assertFails(getDocs(collection(waliDb, "cloud_audit_logs")));
  await assertSucceeds(getDocs(collection(adminDb, "cloud_audit_logs")));

  await assertSucceeds(
    setDoc(doc(adminDb, "app_meta", "config"), {
      developerEmail: SUPER_ADMIN_EMAIL,
      projectId: PROJECT_ID,
      databaseId: DATABASE_ID,
      appName: "MY RIMUT",
      syncNote: "OK",
      updatedAt: pastNow(),
    })
  );
  await assertSucceeds(getDoc(doc(waliDb, "app_meta", "config")));
  await assertFails(
    setDoc(doc(waliDb, "app_meta", "config"), {
      developerEmail: "evil@gmail.com",
      projectId: PROJECT_ID,
      databaseId: DATABASE_ID,
      appName: "HACKED",
      updatedAt: pastNow(),
    })
  );
});

test("staff_admins marker is Super Admin only; approved Admin Terpadu can approve USTAZ and sync lookups/ustaz_cloud but cannot promote ADMIN", async () => {
  const superDb = getSuperAdminDb();
  const staffUid = "staff_admin_uid";
  const staffDb = getUserDb(staffUid, "staffadmin@gmail.com");
  const otherAdminReqUid = "other_admin_req";
  const ustazDb = getUserDb(USTAZ_UID, "ustaz@gmail.com");
  const waliDb = getUserDb(WALI_UID, "wali@gmail.com");

  // Seed profiles including optional googleName
  await assertSucceeds(
    setDoc(
      doc(ustazDb, "users", USTAZ_UID),
      makeUserPayload(USTAZ_UID, "ustaz@gmail.com", "USTAZ", "PENDING", {
        fullName: "Ustadz Ahmad Fauzi",
        googleName: "Ahmad Google Name",
      })
    )
  );
  await assertSucceeds(
    setDoc(
      doc(getUserDb(otherAdminReqUid), "users", otherAdminReqUid),
      makeUserPayload(otherAdminReqUid, "otheradmin@gmail.com", "ADMIN", "PENDING")
    )
  );
  await assertSucceeds(
    setDoc(
      doc(staffDb, "users", staffUid),
      makeUserPayload(staffUid, "staffadmin@gmail.com", "ADMIN", "PENDING")
    )
  );

  // Non-super-admin cannot create staff_admins marker
  await assertFails(
    setDoc(doc(staffDb, "staff_admins", staffUid), {
      uid: staffUid,
      email: "staffadmin@gmail.com",
      approvedBy: "self",
      createdAt: pastNow(),
    })
  );

  // Super Admin grants staff_admins marker
  await assertSucceeds(
    setDoc(doc(superDb, "staff_admins", staffUid), {
      uid: staffUid,
      email: "staffadmin@gmail.com",
      approvedBy: SUPER_ADMIN_EMAIL,
      createdAt: pastNow(),
    })
  );

  // Approved Admin Terpadu can list users & cloud_audit_logs
  const userListSnap = await assertSucceeds(getDocs(collection(staffDb, "users")));
  assert.equal(userListSnap.size, 3);
  await assertSucceeds(getDocs(collection(staffDb, "cloud_audit_logs")));

  // Approved Admin Terpadu can approve USTAZ
  await assertSucceeds(
    updateDoc(doc(staffDb, "users", USTAZ_UID), {
      status: "APPROVED",
      approvedBy: "staffadmin@gmail.com",
      approvalNote: "Disetujui Admin Terpadu",
      updatedAt: pastNow(),
    })
  );

  // Approved Admin Terpadu CANNOT approve another ADMIN or escalate USTAZ to ADMIN/SUPER_ADMIN
  await assertFails(
    updateDoc(doc(staffDb, "users", otherAdminReqUid), {
      status: "APPROVED",
      approvedBy: "staffadmin@gmail.com",
      updatedAt: pastNow(),
    })
  );
  await assertFails(
    updateDoc(doc(staffDb, "users", USTAZ_UID), {
      roleCode: "ADMIN",
      updatedAt: pastNow(),
    })
  );
  await assertFails(
    updateDoc(doc(staffDb, "users", USTAZ_UID), {
      roleCode: "SUPER_ADMIN",
      updatedAt: pastNow(),
    })
  );

  // Approved Admin Terpadu can upsert/delete ustaz_cloud & santri_lookup
  const ustazCloudDoc = {
    userId: USTAZ_UID,
    kodeUstaz: "UST-TEST01",
    namaLengkap: "Ustadz Ahmad Fauzi",
    jenisKelamin: "L",
    noHp: "081234567890",
    email: "ustaz@gmail.com",
    alamat: "",
    keahlian: "Fiqih",
    kelompokKajian: "Halaqoh Ahmad",
    isActive: true,
    visibility: "PESANTREN_STAFF",
    updatedAt: pastNow(),
  };
  await assertFails(setDoc(doc(waliDb, "ustaz_cloud", USTAZ_UID), ustazCloudDoc));
  await assertSucceeds(setDoc(doc(staffDb, "ustaz_cloud", USTAZ_UID), ustazCloudDoc));

  // Filtered query on ustaz_cloud succeeds for signed-in users; unfiltered list fails
  const ustazListSnap = await assertSucceeds(
    getDocs(
      query(collection(waliDb, "ustaz_cloud"), where("visibility", "==", "PESANTREN_STAFF"))
    )
  );
  assert.equal(ustazListSnap.size, 1);
  await assertFails(getDocs(collection(waliDb, "ustaz_cloud")));

  // Admin Terpadu can manage santri_lookup and wali_phone_index
  await assertSucceeds(
    setDoc(doc(staffDb, "santri_lookup", "RM2026001"), {
      ownerId: staffUid,
      nis: "RM2026001",
      namaLengkap: "Budi Santri",
      kelas: "Ula A",
      kelompokKajian: "Halaqoh Ahmad",
      ustazPengampuNama: "Ustadz Ahmad Fauzi",
      waliPhoneNormalized: "6281234567890",
      status: "Aktif",
      updatedAt: pastNow(),
    })
  );
  await assertSucceeds(getDocs(collection(staffDb, "santri_lookup")));
  await assertSucceeds(deleteDoc(doc(staffDb, "santri_lookup", "RM2026001")));
  await assertSucceeds(deleteDoc(doc(staffDb, "ustaz_cloud", USTAZ_UID)));
});

test("approved PIMPINAN can read-only list users, santri_lookup, and cloud_audit_logs but cannot write", async () => {
  const pimpinanUid = "pimpinan_approved_uid";
  const pimpinanDb = getUserDb(pimpinanUid, "pimpinan@gmail.com");

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    await setDoc(
      doc(db, "users", pimpinanUid),
      makeUserPayload(pimpinanUid, "pimpinan@gmail.com", "PIMPINAN", "APPROVED")
    );
    await setDoc(
      doc(db, "users", WALI_UID),
      makeUserPayload(WALI_UID, "wali@gmail.com", "WALI_SANTRI", "APPROVED")
    );
    await setDoc(doc(db, "santri_lookup", "RM2026010"), {
      ownerId: SUPER_ADMIN_UID,
      nis: "RM2026010",
      namaLengkap: "Ahmad Santri",
      kelas: "Ulya A",
      kelompokKajian: "Fiqih",
      ustazPengampuNama: "Ust. Halim",
      waliPhoneNormalized: "6281234567890",
      status: "Aktif",
      updatedAt: pastNow(),
    });
  });

  await assertSucceeds(getDocs(collection(pimpinanDb, "users")));
  await assertSucceeds(getDoc(doc(pimpinanDb, "users", WALI_UID)));
  await assertSucceeds(getDocs(collection(pimpinanDb, "santri_lookup")));
  await assertSucceeds(getDocs(collection(pimpinanDb, "cloud_audit_logs")));

  // Pimpinan must remain strictly read-only on other users & santri_lookup
  await assertFails(
    updateDoc(doc(pimpinanDb, "users", WALI_UID), {
      approvalNote: "Tampered by pimpinan",
      updatedAt: pastNow(),
    })
  );
  await assertFails(deleteDoc(doc(pimpinanDb, "users", WALI_UID)));
  await assertFails(deleteDoc(doc(pimpinanDb, "santri_lookup", "RM2026010")));
});

test("perizinan_cloud and pembinaan_cloud sync to linked Wali via recipientUids; Ustaz manages pengumuman and kegiatan (no delete)", async () => {
  const adminDb = getSuperAdminDb();
  const waliDb = getUserDb(WALI_UID, "wali@gmail.com");
  const otherDb = getUserDb(OTHER_UID, "other@gmail.com");
  const ustazDb = getUserDb(USTAZ_UID, "ustaz@gmail.com");

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    await setDoc(doc(db, "users", WALI_UID), makeUserPayload(WALI_UID, "wali@gmail.com", "WALI_SANTRI", "APPROVED"));
    await setDoc(doc(db, "users", OTHER_UID), makeUserPayload(OTHER_UID, "other@gmail.com", "WALI_SANTRI", "APPROVED"));
    await setDoc(doc(db, "users", USTAZ_UID), makeUserPayload(USTAZ_UID, "ustaz@gmail.com", "USTAZ", "APPROVED"));
  });

  // Wali submits Menunggu leave request
  await assertSucceeds(
    setDoc(doc(waliDb, "perizinan_cloud", "iz_test_1"), {
      docKey: "iz_test_1",
      collectionType: "perizinan_cloud",
      ownerUid: WALI_UID,
      santriNis: "RM001",
      title: "Izin Ahmad",
      status: "Menunggu",
      category: "Perizinan",
      dateIso: "2026-12-30",
      targetAudience: "Wali Santri",
      recipientUids: [WALI_UID],
      payloadJson: JSON.stringify({ nis: "RM001", santriNama: "Ahmad", alasan: "Acara keluarga", status: "Menunggu" }),
      updatedBy: "Wali Ahmad",
      updatedAt: pastNow(),
    })
  );

  // Wali cannot update status to Disetujui; Admin can
  await assertFails(
    updateDoc(doc(waliDb, "perizinan_cloud", "iz_test_1"), { status: "Disetujui", updatedAt: pastNow() })
  );
  await assertSucceeds(
    updateDoc(doc(adminDb, "perizinan_cloud", "iz_test_1"), { status: "Disetujui", updatedAt: pastNow() })
  );
  // Linked Wali reads via recipientUids; unrelated Wali denied
  await assertSucceeds(getDoc(doc(waliDb, "perizinan_cloud", "iz_test_1")));
  await assertFails(getDoc(doc(otherDb, "perizinan_cloud", "iz_test_1")));

  // Ustaz creates pembinaan record targeting linked Wali; Wali can read-only
  await assertSucceeds(
    setDoc(doc(ustazDb, "pembinaan_cloud", "pmb_test_1"), {
      docKey: "pmb_test_1",
      collectionType: "pembinaan_cloud",
      ownerUid: WALI_UID,
      santriNis: "RM001",
      title: "Terlambat - Ahmad",
      status: "Proses",
      category: "Ringan",
      dateIso: "2026-12-30",
      targetAudience: "Wali Santri",
      recipientUids: [WALI_UID],
      payloadJson: JSON.stringify({ nis: "RM001", santriNama: "Ahmad", jenisPelanggaran: "Terlambat" }),
      updatedBy: "Ust. Hasan",
      updatedAt: pastNow(),
    })
  );
  await assertSucceeds(getDoc(doc(waliDb, "pembinaan_cloud", "pmb_test_1")));
  await assertFails(getDoc(doc(otherDb, "pembinaan_cloud", "pmb_test_1")));
  await assertFails(updateDoc(doc(waliDb, "pembinaan_cloud", "pmb_test_1"), { status: "Selesai", updatedAt: pastNow() }));

  // Ustaz creates pengumuman & kegiatan but cannot delete them
  await assertSucceeds(
    setDoc(doc(ustazDb, "pengumuman_cloud", "ann_ustaz_1"), {
      docKey: "ann_ustaz_1",
      collectionType: "pengumuman_cloud",
      ownerUid: USTAZ_UID,
      title: "Pengumuman Kajian",
      status: "Diterbitkan",
      category: "Wali Santri",
      dateIso: "2026-12-30",
      targetAudience: "Wali Santri",
      payloadJson: JSON.stringify({ judul: "Pengumuman Kajian", isi: "Besok malam" }),
      updatedBy: "Ust. Hasan",
      updatedAt: pastNow(),
    })
  );
  await assertFails(deleteDoc(doc(ustazDb, "pengumuman_cloud", "ann_ustaz_1")));
  await assertSucceeds(
    setDoc(doc(ustazDb, "kegiatan_cloud", "keg_ustaz_1"), {
      docKey: "keg_ustaz_1",
      collectionType: "kegiatan_cloud",
      ownerUid: USTAZ_UID,
      title: "Muhadhoroh",
      status: "Terjadwal",
      category: "Semua Pengguna",
      dateIso: "2026-12-31",
      targetAudience: "Semua Pengguna",
      payloadJson: JSON.stringify({ namaKegiatan: "Muhadhoroh" }),
      updatedBy: "Ust. Hasan",
      updatedAt: pastNow(),
    })
  );
  await assertFails(deleteDoc(doc(ustazDb, "kegiatan_cloud", "keg_ustaz_1")));
  await assertSucceeds(deleteDoc(doc(adminDb, "kegiatan_cloud", "keg_ustaz_1")));
});

test("security hardening blocks isAlsoUstaz/approvedBy self-escalation, non-Wali perizinan, bill tampering, and quota counter resets", async () => {
  const adminDb = getSuperAdminDb();
  const waliDb = getUserDb(WALI_UID, "wali@gmail.com");
  const alumniDb = getUserDb(ALUMNI_UID, "alumni@gmail.com");

  // Self-registration cannot claim isAlsoUstaz=true or forge approvedBy
  await assertFails(
    setDoc(
      doc(waliDb, "users", WALI_UID),
      makeUserPayload(WALI_UID, "wali@gmail.com", "WALI_SANTRI", "APPROVED", { isAlsoUstaz: true })
    )
  );
  await assertFails(
    setDoc(
      doc(alumniDb, "users", ALUMNI_UID),
      makeUserPayload(ALUMNI_UID, "alumni@gmail.com", "ALUMNI", "APPROVED", { approvedBy: SUPER_ADMIN_EMAIL })
    )
  );

  // Valid registrations still succeed
  await assertSucceeds(
    setDoc(doc(waliDb, "users", WALI_UID), makeUserPayload(WALI_UID, "wali@gmail.com", "WALI_SANTRI", "APPROVED"))
  );
  await assertSucceeds(
    setDoc(doc(alumniDb, "users", ALUMNI_UID), makeUserPayload(ALUMNI_UID, "alumni@gmail.com", "ALUMNI", "APPROVED"))
  );

  // Alumni cannot create santri perizinan requests
  await assertFails(
    setDoc(doc(alumniDb, "perizinan_cloud", "iz_alumni_deny"), {
      docKey: "iz_alumni_deny",
      collectionType: "perizinan_cloud",
      ownerUid: ALUMNI_UID,
      santriNis: "RM001",
      title: "Unauthorized Leave",
      status: "Menunggu",
      category: "Perizinan",
      dateIso: "2026-12-30",
      payloadJson: JSON.stringify({ nis: "RM001" }),
      updatedAt: pastNow(),
    })
  );

  // Linked Wali cannot tamper with bill title/nominal/category/status
  await assertSucceeds(
    setDoc(doc(adminDb, "student_bills_cloud", "bill_sec_1"), {
      docKey: "bill_sec_1",
      collectionType: "student_bills_cloud",
      ownerUid: SUPER_ADMIN_UID,
      santriNis: "RM001",
      title: "Syahriah Januari",
      status: "Belum Lunas",
      category: "Syahriah",
      nominal: 350000,
      dateIso: "2026-12-30",
      recipientUids: [WALI_UID],
      payloadJson: JSON.stringify({ nominal: 350000, status: "Belum Lunas" }),
      updatedBy: "Admin",
      updatedAt: pastNow(),
    })
  );
  await assertFails(
    updateDoc(doc(waliDb, "student_bills_cloud", "bill_sec_1"), {
      title: "Gratis",
      updatedAt: pastNow(),
    })
  );
  await assertFails(
    updateDoc(doc(waliDb, "student_bills_cloud", "bill_sec_1"), {
      nominal: 1,
      updatedAt: pastNow(),
    })
  );
  await assertSucceeds(
    updateDoc(doc(waliDb, "student_bills_cloud", "bill_sec_1"), {
      payloadJson: JSON.stringify({ nominal: 350000, status: "Belum Lunas", statusVerifikasi: "MENUNGGU_VERIFIKASI" }),
      updatedBy: "Wali Ahmad",
      updatedAt: pastNow(),
    })
  );

  // Alumni (Bahtsul-eligible) cannot reset AI daily counter downward
  await assertSucceeds(
    setDoc(doc(alumniDb, "bahtsul_ai_daily_counters", "2026-12-30_global"), {
      count: 5,
      updatedAt: pastNow(),
    })
  );
  await assertFails(
    updateDoc(doc(alumniDb, "bahtsul_ai_daily_counters", "2026-12-30_global"), {
      count: 0,
      updatedAt: pastNow(),
    })
  );
  await assertSucceeds(
    updateDoc(doc(alumniDb, "bahtsul_ai_daily_counters", "2026-12-30_global"), {
      count: 6,
      updatedAt: pastNow(),
    })
  );
});

test("app_meta/release_info validates optional APK size fields and staff-only writes", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: "admin@gmail.com" }).firestore();
  const waliDb = testEnv.authenticatedContext(WALI_UID, { email: "wali@gmail.com" }).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "staff_admins", ADMIN_UID), {
      uid: ADMIN_UID,
      email: "admin@gmail.com",
      fullName: "Admin Terpadu",
      roleCode: "ADMIN",
      status: "APPROVED",
      createdAt: pastNow(),
    });
    await setDoc(doc(db, "users", ADMIN_UID), makeUserPayload(ADMIN_UID, "admin@gmail.com", "ADMIN", "APPROVED"));
    await setDoc(doc(db, "users", WALI_UID), makeUserPayload(WALI_UID, "wali@gmail.com", "WALI_SANTRI", "APPROVED"));
  });

  // Valid with optional apkSizeBytes & apkSizeLabel
  await assertSucceeds(
    setDoc(doc(adminDb, "app_meta", "release_info"), {
      latestVersionName: "1.2.0",
      latestVersionCode: 10,
      apkDownloadUrl: "https://github.com/riyadlulmuttaqien7901-sudo/MY-RIMUT/releases/download/v1.2.0/MY-RIMUT-v1.2.0.apk",
      webPageUrl: "https://riyadlulmuttaqien7901-sudo.github.io/MY-RIMUT/",
      versionJsonUrl: "https://riyadlulmuttaqien7901-sudo.github.io/MY-RIMUT/version.json",
      releaseNotes: "Pembaruan fitur dan perbaikan stabilitas.",
      publishedDate: "2026-12-30",
      apkSizeBytes: 29779558,
      apkSizeLabel: "28.4 MB",
      isForceUpdate: false,
      isSharedToUsers: false,
      sharedAtLabel: "",
      updatedBy: "GitHub Actions CI",
      updatedAt: pastNow(),
    })
  );

  // Backward-compatible without apkSizeBytes / apkSizeLabel
  await assertSucceeds(
    setDoc(doc(adminDb, "app_meta", "release_info"), {
      latestVersionName: "1.2.1",
      latestVersionCode: 11,
      updatedAt: pastNow(),
    })
  );

  // Reject negative APK size
  await assertFails(
    setDoc(doc(adminDb, "app_meta", "release_info"), {
      latestVersionName: "1.2.2",
      latestVersionCode: 12,
      apkSizeBytes: -10,
      updatedAt: pastNow(),
    })
  );

  // Reject unexpected extra field
  await assertFails(
    setDoc(doc(adminDb, "app_meta", "release_info"), {
      latestVersionName: "1.2.2",
      latestVersionCode: 12,
      unexpectedField: "nope",
      updatedAt: pastNow(),
    })
  );

  // Non-staff user can read but cannot write
  await assertSucceeds(getDoc(doc(waliDb, "app_meta", "release_info")));
  await assertFails(
    setDoc(doc(waliDb, "app_meta", "release_info"), {
      latestVersionName: "9.9.9",
      latestVersionCode: 999,
      updatedAt: pastNow(),
    })
  );
});

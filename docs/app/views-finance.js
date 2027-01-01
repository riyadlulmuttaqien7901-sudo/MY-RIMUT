import { el, todayIso, formatRp, isStaffAdminRole, sanitizeId } from './utils.js';
import { COLS, upsertOp, deleteOp, recPayload, resolveRecipientsForNis, toast } from './store.js';

export function renderRekening(state, ctx) {
  const staff = isStaffAdminRole(state.profile?.roleCode);
  const items = state.data[COLS.REKENING] || [];
  const openForm = (existing) => {
    const d = existing ? recPayload(existing) : {};
    const bank = el('input', { class: 'input', value: d.namaBank || '', placeholder: 'BSI / BRI / BCA / Mandiri' });
    const norek = el('input', { class: 'input', value: d.nomorRekening || '', placeholder: 'Nomor rekening' });
    const an = el('input', { class: 'input', value: d.atasNama || 'Pondok Pesantren Riyadlul Muttaqien' });
    const untuk = el('input', { class: 'input', value: d.peruntukan || 'Semua Pembayaran' });
    ctx.openSheet(existing ? 'Edit Rekening Pesantren' : 'Tambah Rekening Pesantren', [
      el('div', { class: 'field' }, el('label', {}, 'Nama Bank'), bank),
      el('div', { class: 'field' }, el('label', {}, 'Nomor Rekening'), norek),
      el('div', { class: 'field' }, el('label', {}, 'Atas Nama'), an),
      el('div', { class: 'field' }, el('label', {}, 'Peruntukan'), untuk),
      el('button', { class: 'btn btn-primary btn-block', onClick: async () => {
        if (!bank.value.trim() || !norek.value.trim()) return toast('Bank dan nomor rekening wajib diisi.', true);
        const key = existing?.docKey || sanitizeId(`rek_${bank.value.trim().slice(0, 14)}_${norek.value.replace(/\D/g, '')}`);
        try {
          await upsertOp(COLS.REKENING, key, { title: `${bank.value.trim()} • ${norek.value.trim()}`, status: 'Aktif', category: untuk.value.trim() }, {
            namaBank: bank.value.trim(), nomorRekening: norek.value.trim(), atasNama: an.value.trim(), peruntukan: untuk.value.trim(), saldoTercatat: d.saldoTercatat || 0, isActive: true
          });
          ctx.closeSheet();
          toast('Rekening pesantren disimpan.');
        } catch (e) { toast(e.message, true); }
      } }, 'Simpan Rekening')
    ]);
  };
  return [
    staff ? el('button', { class: 'btn btn-primary btn-block', onClick: () => openForm(null) }, '+ Tambah Rekening Pesantren') : null,
    ...(items.length ? items.map((rec) => {
      const d = recPayload(rec);
      return el('div', { class: 'card' },
        el('div', { class: 'card-header' },
          el('div', { class: 'card-title' }, d.namaBank || rec.title),
          el('span', { class: 'pill ok' }, d.peruntukan || 'Aktif')
        ),
        el('div', { style: { fontSize: '19px', fontWeight: '800', color: 'var(--emerald-900)' }, class: 'mono' }, d.nomorRekening || ''),
        el('div', { class: 'card-meta' }, `a.n. ${d.atasNama || '-'}`),
        el('div', { class: 'btn-row' },
          el('button', { class: 'btn btn-sm btn-tonal', onClick: () => navigator.clipboard?.writeText(d.nomorRekening || '').then(() => toast('Nomor rekening disalin.')) }, 'Salin No. Rek'),
          staff ? el('button', { class: 'btn btn-sm btn-outline', onClick: () => openForm(rec) }, 'Edit') : null,
          staff ? el('button', { class: 'btn btn-sm btn-danger', onClick: async () => {
            if (!confirm('Hapus rekening ini?')) return;
            try { await deleteOp(COLS.REKENING, rec.docKey || rec._id); toast('Rekening dihapus.'); } catch (e) { toast(e.message, true); }
          } }, 'Hapus') : null
        )
      );
    }) : [el('div', { class: 'empty-box' }, 'Belum ada rekening pesantren terdaftar.')])
  ];
}

function billKeyOf(rec) {
  return rec?.docKey || rec?._id || '';
}

function getBillAmounts(rec) {
  const d = recPayload(rec);
  const total = Math.max(0, Number(d.nominal ?? rec?.nominal ?? 0));
  const terbayar = Math.max(0, Number(d.terbayar ?? 0));
  const sisa = Math.max(0, total - terbayar);
  return { d, total, terbayar, sisa };
}

function getRekeningEntries(state) {
  const list = (state.data[COLS.REKENING] || []).map((r) => {
    const d = recPayload(r);
    const label = `${d.namaBank || r.title || 'Bank'} - ${d.nomorRekening || ''}`.trim();
    return {
      value: label,
      label: d.atasNama ? `${label} (a.n. ${d.atasNama})` : label,
      nomor: String(d.nomorRekening || '').trim(),
      atasNama: String(d.atasNama || '').trim(),
      metode: /ovo|dana|gopay|shopeepay|qris|linkaja/i.test(String(d.namaBank || '')) ? 'E-Wallet' : 'Transfer Bank'
    };
  });
  return list.concat([
    { value: 'Transfer Bank Lainnya', label: 'Transfer Bank Lainnya', nomor: '', atasNama: '', metode: 'Transfer Bank' },
    { value: 'Tunai di Bendahara', label: 'Tunai di Bendahara', nomor: '', atasNama: '', metode: 'Tunai' }
  ]);
}

function copyRekening(nomor) {
  if (!nomor) return toast('Pilih rekening dengan nomor yang valid untuk disalin.', true);
  if (navigator.clipboard?.writeText) {
    navigator.clipboard.writeText(nomor)
      .then(() => toast(`Nomor rekening ${nomor} disalin.`))
      .catch(() => toast(`Gagal menyalin. Salin manual: ${nomor}`, true));
  } else {
    toast(`Salin manual: ${nomor}`);
  }
}

function getUnpaidBills(state) {
  return (state.data[COLS.BILLS] || []).filter((b) => {
    const { d, sisa } = getBillAmounts(b);
    const st = d.status || b.status || '';
    return sisa > 0 && st !== 'Lunas';
  });
}

function findLinkedBill(state, kirimanPayload) {
  const bills = state.data[COLS.BILLS] || [];
  if (kirimanPayload.linkedBillKey) {
    const byKey = bills.find((b) => billKeyOf(b) === kirimanPayload.linkedBillKey);
    if (byKey) return byKey;
  }
  if (kirimanPayload.nomorKiriman) {
    const byRef = bills.find((b) => recPayload(b).lastKirimanNomor === kirimanPayload.nomorKiriman);
    if (byRef) return byRef;
  }
  return null;
}

function findPendingKirimanForBill(state, billRec, billPayload) {
  const bKey = billKeyOf(billRec);
  return (state.data[COLS.KIRIMAN] || []).find((k) => {
    const kd = recPayload(k);
    const st = kd.status || k.status || '';
    if (st !== 'Menunggu') return false;
    if (bKey && kd.linkedBillKey === bKey) return true;
    if (billPayload.lastKirimanNomor && kd.nomorKiriman === billPayload.lastKirimanNomor) return true;
    return false;
  }) || null;
}

function openPayBillSheet(billRec, state, ctx) {
  const { d: bd, total, terbayar, sisa } = getBillAmounts(billRec);
  const bKey = billKeyOf(billRec);
  const billTitle = bd.judulTagihan || billRec.title || 'Tagihan Santri';
  const santriNama = bd.santriNama || '';
  const nis = bd.nis || billRec.santriNis || '';
  const rekEntries = getRekeningEntries(state);

  const nom = el('input', {
    class: 'input',
    type: 'number',
    value: String(sisa),
    placeholder: `Maks ${sisa}`
  });
  const rekSelect = el('select', { class: 'select' },
    rekEntries.map((r) => el('option', { value: r.value }, r.label))
  );
  const rekHint = el('div', { class: 'card-meta' }, '');
  const updateRekHint = () => {
    const sel = rekEntries.find((r) => r.value === rekSelect.value);
    rekHint.textContent = sel?.nomor
      ? `No. Rek: ${sel.nomor}${sel.atasNama ? ` • a.n. ${sel.atasNama}` : ''}`
      : 'Tidak ada nomor rekening untuk disalin pada opsi ini.';
  };
  rekSelect.addEventListener('change', updateRekHint);
  updateRekHint();

  const cat = el('textarea', { class: 'textarea', placeholder: 'Catatan transfer / nama pengirim (opsional)' });

  ctx.openSheet('Bayar Tagihan Santri', [
    el('div', { class: 'notice info' },
      el('div', { style: { fontWeight: '800', marginBottom: '4px' } }, billTitle),
      el('div', {}, `${santriNama || 'Santri'}${nis ? ` (NIS ${nis})` : ''}`),
      el('div', { style: { marginTop: '6px' } }, `Total: ${formatRp(total)} • Terbayar: ${formatRp(terbayar)}`),
      el('div', { style: { fontWeight: '800', color: 'var(--emerald-900)', marginTop: '2px' } }, `Sisa Tagihan: ${formatRp(sisa)}`)
    ),
    el('div', { class: 'field' },
      el('label', {}, 'Nominal Pembayaran (Rp) — boleh cicilan'),
      el('div', { class: 'btn-row', style: { alignItems: 'center', marginTop: '0' } },
        el('div', { style: { flex: '1' } }, nom),
        el('button', {
          class: 'btn btn-sm btn-tonal',
          type: 'button',
          onClick: () => { nom.value = String(sisa); }
        }, 'Penuh')
      )
    ),
    el('div', { class: 'field' },
      el('label', {}, 'Rekening / E-Wallet Tujuan'),
      rekSelect,
      el('div', { style: { display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px', marginTop: '6px' } },
        rekHint,
        el('button', {
          class: 'btn btn-sm btn-tonal',
          type: 'button',
          onClick: () => {
            const sel = rekEntries.find((r) => r.value === rekSelect.value);
            copyRekening(sel?.nomor || '');
          }
        }, 'Salin No. Rek')
      )
    ),
    el('div', { class: 'field' }, el('label', {}, 'Catatan Pembayaran'), cat),
    el('button', {
      class: 'btn btn-primary btn-block',
      onClick: async () => {
        const payNom = Math.round(Number(nom.value) || 0);
        if (payNom <= 0) return toast('Nominal pembayaran harus lebih dari Rp0.', true);
        if (payNom > sisa) return toast(`Nominal melebihi sisa tagihan (${formatRp(sisa)}).`, true);
        const sel = rekEntries.find((r) => r.value === rekSelect.value);
        const no = `KRM-${Date.now().toString().slice(-7)}`;
        const today = todayIso();
        try {
          await upsertOp(COLS.KIRIMAN, no, {
            title: `Kirim Uang Anak: ${santriNama || state.profile.fullName}`,
            santriNis: nis,
            status: 'Menunggu',
            category: 'Kirim Uang Anak',
            nominal: payNom,
            dateIso: today,
            ownerUid: state.user.uid,
            ownerEmail: state.user.email,
            targetAudience: 'Pengurus'
          }, {
            nomorKiriman: no,
            santriNama,
            nis,
            waliNama: state.profile.fullName,
            keperluan: 'Kirim Uang Anak',
            jenisKiriman: 'Uang Bulanan',
            nominal: payNom,
            tanggal: today,
            metode: sel?.metode || 'Transfer Bank',
            rekeningTujuan: rekSelect.value,
            catatan: cat.value.trim(),
            status: 'Menunggu',
            linkedBillKey: bKey,
            linkedBillTitle: billTitle
          });
          await upsertOp(COLS.BILLS, bKey, { ...billRec }, {
            ...bd,
            statusVerifikasi: 'MENUNGGU',
            tanggalKirimBukti: today,
            catatanPembayaran: cat.value.trim(),
            lastKirimanNomor: no
          });
          ctx.closeSheet();
          toast(`Pembayaran ${formatRp(payNom)} terkirim (${no}) & menunggu verifikasi Admin.`);
        } catch (e) {
          toast(e.message || 'Gagal mengirim pembayaran tagihan.', true);
        }
      }
    }, 'Kirim Pembayaran Tagihan')
  ]);
}

export function renderBills(state, ctx) {
  const staff = isStaffAdminRole(state.profile?.roleCode);
  const items = state.data[COLS.BILLS] || [];
  const openForm = () => {
    const nis = el('input', { class: 'input', placeholder: 'NIS santri' });
    const nama = el('input', { class: 'input', placeholder: 'Nama santri' });
    const judul = el('input', { class: 'input', placeholder: 'Contoh: SPP & Uang Makan Mei 2026' });
    const periode = el('input', { class: 'input', value: todayIso().slice(0, 7) });
    const nominal = el('input', { class: 'input', type: 'number', placeholder: 'Contoh: 500000' });
    const jatuh = el('input', { class: 'input', type: 'date', value: todayIso() });
    ctx.openSheet('Buat Tagihan Santri', [
      el('div', { class: 'grid-2' },
        el('div', { class: 'field' }, el('label', {}, 'NIS'), nis),
        el('div', { class: 'field' }, el('label', {}, 'Nama Santri'), nama)
      ),
      el('div', { class: 'field' }, el('label', {}, 'Judul Tagihan'), judul),
      el('div', { class: 'grid-2' },
        el('div', { class: 'field' }, el('label', {}, 'Nominal (Rp)'), nominal),
        el('div', { class: 'field' }, el('label', {}, 'Jatuh Tempo'), jatuh)
      ),
      el('div', { class: 'field' }, el('label', {}, 'Periode (YYYY-MM)'), periode),
      el('button', { class: 'btn btn-primary btn-block', onClick: async () => {
        if (!nis.value.trim() || !judul.value.trim()) return toast('NIS dan judul wajib diisi.', true);
        const recips = await resolveRecipientsForNis(nis.value.trim());
        const key = sanitizeId(`bill_${nis.value.trim()}_${periode.value.trim()}_${judul.value.trim().slice(0, 20)}`);
        try {
          await upsertOp(COLS.BILLS, key, {
            title: `${judul.value.trim()} - ${nama.value.trim()}`, santriNis: nis.value.trim(),
            status: 'Belum Lunas', category: 'Bulanan', nominal: Number(nominal.value) || 0, dateIso: jatuh.value,
            ownerUid: recips[0] || state.user.uid, recipientUids: recips, targetAudience: 'Wali Santri'
          }, {
            santriNama: nama.value.trim(), nis: nis.value.trim(), judulTagihan: judul.value.trim(), jenis: 'Bulanan',
            bulanPeriode: periode.value.trim(), nominal: Number(nominal.value) || 0, terbayar: 0, status: 'Belum Lunas',
            jatuhTempo: jatuh.value, statusVerifikasi: 'BELUM_BAYAR'
          });
          ctx.closeSheet();
          toast('Tagihan dibuat & dikirim ke akun Wali Santri.');
        } catch (e) { toast(e.message, true); }
      } }, 'Terbitkan Tagihan')
    ]);
  };
  return [
    staff ? el('button', { class: 'btn btn-primary btn-block', onClick: openForm }, '+ Buat Tagihan Santri') : null,
    ...(items.length ? items.map((rec) => {
      const { d, total, terbayar, sisa } = getBillAmounts(rec);
      const st = d.status || rec.status;
      const verif = d.statusVerifikasi || 'BELUM_BAYAR';
      const canWaliPay = !staff && sisa > 0 && st !== 'Lunas';
      const payLabel = verif === 'DITOLAK' ? 'Bayar Ulang Tagihan' : verif === 'MENUNGGU' ? 'Bayar / Kirim Lagi' : 'Bayar Tagihan';
      return el('div', {
        class: 'card',
        style: canWaliPay ? { cursor: 'pointer' } : undefined,
        onClick: canWaliPay ? () => openPayBillSheet(rec, state, ctx) : undefined
      },
        el('div', { class: 'card-header' },
          el('div', { class: 'card-title' }, d.judulTagihan || rec.title),
          el('span', { class: `pill ${st === 'Lunas' ? 'ok' : 'warn'}` }, st)
        ),
        el('div', { style: { fontSize: '18px', fontWeight: '800', color: 'var(--emerald-900)' } }, formatRp(total)),
        (terbayar > 0 || (sisa > 0 && sisa < total))
          ? el('div', { class: 'card-meta', style: { fontWeight: '700', color: 'var(--emerald-900)' } }, `Terbayar ${formatRp(terbayar)} • Sisa ${formatRp(sisa)}`)
          : null,
        el('div', { class: 'card-meta' }, `${d.santriNama || ''} (NIS ${d.nis || rec.santriNis}) • Tempo ${d.jatuhTempo || rec.dateIso}`),
        verif === 'MENUNGGU'
          ? el('div', { style: { marginTop: '6px' } }, el('span', { class: 'pill warn' }, `Menunggu Verifikasi${d.lastKirimanNomor ? ` • ${d.lastKirimanNomor}` : ''}`))
          : verif === 'DITOLAK'
            ? el('div', { style: { marginTop: '6px' } }, el('span', { class: 'pill danger' }, `Pembayaran Ditolak${d.lastKirimanNomor ? ` • ${d.lastKirimanNomor}` : ''}`))
            : null,
        canWaliPay ? el('div', { class: 'btn-row' },
          el('button', {
            class: 'btn btn-sm btn-primary',
            onClick: (e) => { e.stopPropagation(); openPayBillSheet(rec, state, ctx); }
          }, payLabel)
        ) : null,
        (staff && st !== 'Lunas') ? el('div', { class: 'btn-row' },
          el('button', { class: 'btn btn-sm btn-primary', onClick: async (e) => {
            e.stopPropagation();
            const pendingK = findPendingKirimanForBill(state, rec, d);
            try {
              await upsertOp(COLS.BILLS, billKeyOf(rec), { ...rec, status: 'Lunas' }, {
                ...d,
                status: 'Lunas',
                terbayar: total,
                statusVerifikasi: 'DITERIMA',
                verifikasiOleh: state.profile.fullName
              });
              if (pendingK) {
                const kd = recPayload(pendingK);
                await upsertOp(COLS.KIRIMAN, pendingK.docKey || pendingK._id, { ...pendingK, status: 'Diterima' }, {
                  ...kd,
                  status: 'Diterima',
                  sudahMasukRekening: true,
                  tanggalKonfirmasi: todayIso(),
                  verifikasiOleh: state.profile.fullName
                });
              }
              toast(pendingK ? 'Tagihan Lunas & kiriman terkait ikut Diterima.' : 'Tagihan ditandai Lunas.');
            } catch (err) { toast(err.message || 'Gagal memperbarui tagihan.', true); }
          } }, 'Tandai Lunas'),
          verif === 'MENUNGGU' ? el('button', { class: 'btn btn-sm btn-danger', onClick: async (e) => {
            e.stopPropagation();
            const pendingK = findPendingKirimanForBill(state, rec, d);
            try {
              await upsertOp(COLS.BILLS, billKeyOf(rec), { ...rec }, {
                ...d,
                statusVerifikasi: 'DITOLAK',
                verifikasiOleh: state.profile.fullName
              });
              if (pendingK) {
                const kd = recPayload(pendingK);
                await upsertOp(COLS.KIRIMAN, pendingK.docKey || pendingK._id, { ...pendingK, status: 'Ditolak' }, {
                  ...kd,
                  status: 'Ditolak',
                  verifikasiOleh: state.profile.fullName
                });
              }
              toast('Pembayaran tagihan ditolak.');
            } catch (err) { toast(err.message || 'Gagal menolak pembayaran.', true); }
          } }, 'Tolak') : null
        ) : null
      );
    }) : [el('div', { class: 'empty-box' }, 'Belum ada tagihan santri.')])
  ];
}

export function renderKiriman(state, ctx) {
  const staff = isStaffAdminRole(state.profile?.roleCode);
  const items = state.data[COLS.KIRIMAN] || [];
  const unpaidBills = !staff ? getUnpaidBills(state) : [];

  const openSubmit = () => {
    const rekEntries = getRekeningEntries(state);
    const linkSelect = el('select', { class: 'select' },
      [el('option', { value: '' }, 'Kiriman Bebas (Bukan Tagihan)')]
        .concat(unpaidBills.map((b) => {
          const { d, sisa } = getBillAmounts(b);
          const lbl = `${d.judulTagihan || b.title} — Sisa ${formatRp(sisa)}`;
          return el('option', { value: billKeyOf(b) }, lbl);
        }))
    );
    const nama = el('input', { class: 'input', placeholder: 'Nama santri / pengirim' });
    const nis = el('input', { class: 'input', value: state.profile?.linkedSantriNis?.split(',')[0]?.trim() || '', placeholder: 'NIS (jika untuk santri)' });
    const kep = el('select', { class: 'select' }, ['Kirim Uang Anak', 'SPP / Bulanan', 'Uang Makan', 'Shodaqoh', 'Zakat'].map((k) => el('option', { value: k }, k)));
    const nom = el('input', { class: 'input', type: 'number', placeholder: 'Nominal (Rp)' });
    const fullBtn = el('button', {
      class: 'btn btn-sm btn-tonal',
      type: 'button',
      style: { display: 'none' },
      onClick: () => {
        const bill = unpaidBills.find((b) => billKeyOf(b) === linkSelect.value);
        if (bill) nom.value = String(getBillAmounts(bill).sisa);
      }
    }, 'Penuh');
    const rek = el('select', { class: 'select' },
      rekEntries.map((r) => el('option', { value: r.value }, r.label))
    );
    const rekHint = el('div', { class: 'card-meta' }, '');
    const updateRekHint = () => {
      const sel = rekEntries.find((r) => r.value === rek.value);
      rekHint.textContent = sel?.nomor
        ? `No. Rek: ${sel.nomor}${sel.atasNama ? ` • a.n. ${sel.atasNama}` : ''}`
        : 'Tidak ada nomor rekening untuk disalin.';
    };
    rek.addEventListener('change', updateRekHint);
    updateRekHint();

    const applyLinkedBill = () => {
      const bill = unpaidBills.find((b) => billKeyOf(b) === linkSelect.value);
      if (bill) {
        const { d, sisa } = getBillAmounts(bill);
        nama.value = d.santriNama || nama.value;
        nis.value = d.nis || bill.santriNis || nis.value;
        kep.value = 'Kirim Uang Anak';
        nom.value = String(sisa);
        fullBtn.style.display = '';
      } else {
        fullBtn.style.display = 'none';
      }
    };
    linkSelect.addEventListener('change', applyLinkedBill);

    const cat = el('textarea', { class: 'textarea', placeholder: 'Catatan transfer / nama pengirim' });
    ctx.openSheet('Konfirmasi Kiriman Uang', [
      unpaidBills.length ? el('div', { class: 'field' }, el('label', {}, 'Tautkan ke Tagihan (Opsional)'), linkSelect) : null,
      el('div', { class: 'field' }, el('label', {}, 'Nama Santri / Peruntukan'), nama),
      el('div', { class: 'field' }, el('label', {}, 'NIS'), nis),
      el('div', { class: 'field' }, el('label', {}, 'Keperluan'), kep),
      el('div', { class: 'field' },
        el('label', {}, 'Nominal (Rp)'),
        el('div', { class: 'btn-row', style: { alignItems: 'center', marginTop: '0' } },
          el('div', { style: { flex: '1' } }, nom),
          fullBtn
        )
      ),
      el('div', { class: 'field' },
        el('label', {}, 'Rekening Tujuan'),
        rek,
        el('div', { style: { display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px', marginTop: '6px' } },
          rekHint,
          el('button', {
            class: 'btn btn-sm btn-tonal',
            type: 'button',
            onClick: () => {
              const sel = rekEntries.find((r) => r.value === rek.value);
              copyRekening(sel?.nomor || '');
            }
          }, 'Salin No. Rek')
        )
      ),
      el('div', { class: 'field' }, el('label', {}, 'Catatan'), cat),
      el('button', { class: 'btn btn-primary btn-block', onClick: async () => {
        const payNom = Math.round(Number(nom.value) || 0);
        if (payNom <= 0) return toast('Nominal wajib lebih dari 0.', true);
        const linkedBill = unpaidBills.find((b) => billKeyOf(b) === linkSelect.value) || null;
        if (linkedBill) {
          const { sisa } = getBillAmounts(linkedBill);
          if (payNom > sisa) return toast(`Nominal melebihi sisa tagihan (${formatRp(sisa)}).`, true);
        }
        const sel = rekEntries.find((r) => r.value === rek.value);
        const no = `KRM-${Date.now().toString().slice(-7)}`;
        const today = todayIso();
        try {
          await upsertOp(COLS.KIRIMAN, no, {
            title: `${kep.value}: ${nama.value.trim() || state.profile.fullName}`, santriNis: nis.value.trim(),
            status: 'Menunggu', category: kep.value, nominal: payNom, dateIso: today,
            ownerUid: state.user.uid, ownerEmail: state.user.email, targetAudience: 'Pengurus'
          }, {
            nomorKiriman: no, santriNama: nama.value.trim(), nis: nis.value.trim(), waliNama: state.profile.fullName,
            keperluan: kep.value, jenisKiriman: linkedBill ? 'Uang Bulanan' : '',
            nominal: payNom, tanggal: today, metode: sel?.metode || 'Transfer Bank',
            rekeningTujuan: rek.value, catatan: cat.value.trim(), status: 'Menunggu',
            linkedBillKey: linkedBill ? billKeyOf(linkedBill) : '',
            linkedBillTitle: linkedBill ? (recPayload(linkedBill).judulTagihan || linkedBill.title || '') : ''
          });
          if (linkedBill) {
            const bd = recPayload(linkedBill);
            await upsertOp(COLS.BILLS, billKeyOf(linkedBill), { ...linkedBill }, {
              ...bd,
              statusVerifikasi: 'MENUNGGU',
              tanggalKirimBukti: today,
              catatanPembayaran: cat.value.trim(),
              lastKirimanNomor: no
            });
          }
          ctx.closeSheet();
          toast(linkedBill ? `Kiriman terhubung ke tagihan (${no}) menunggu verifikasi Admin.` : 'Konfirmasi kiriman dikirim untuk verifikasi Admin.');
        } catch (e) { toast(e.message, true); }
      } }, 'Kirim Konfirmasi')
    ]);
  };

  return [
    unpaidBills.length ? el('div', { class: 'card', style: { borderLeft: '4px solid var(--emerald-700)' } },
      el('div', { class: 'card-header' },
        el('div', { class: 'card-title' }, `Tagihan Belum Lunas (${unpaidBills.length})`),
        el('span', { class: 'pill warn' }, 'Bayar Cepat')
      ),
      ...unpaidBills.map((b) => {
        const { d, sisa } = getBillAmounts(b);
        return el('div', {
          style: { display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px', padding: '8px 0', borderTop: '1px solid rgba(0,0,0,0.06)' }
        },
          el('div', { style: { flex: '1', minWidth: '0' } },
            el('div', { style: { fontWeight: '700', fontSize: '14px' } }, d.judulTagihan || b.title),
            el('div', { class: 'card-meta' }, `${d.santriNama || 'Santri'} • Sisa ${formatRp(sisa)}`)
          ),
          el('button', {
            class: 'btn btn-sm btn-primary',
            onClick: () => openPayBillSheet(b, state, ctx)
          }, 'Bayar')
        );
      })
    ) : null,
    !staff ? el('button', { class: 'btn btn-primary btn-block', onClick: openSubmit }, '+ Kirim Konfirmasi Transfer')
           : el('div', { class: 'notice info' }, 'Akun Admin & Super Admin mengelola verifikasi transaksi kiriman masuk dan mengatur daftar rekening pesantren.'),
    ...(items.length ? items.map((rec) => {
      const d = recPayload(rec);
      const st = d.status || rec.status;
      return el('div', { class: 'card' },
        el('div', { class: 'card-header' },
          el('div', { class: 'card-title' }, rec.title || d.nomorKiriman),
          el('span', { class: `pill ${st === 'Diterima' ? 'ok' : st === 'Ditolak' ? 'danger' : 'warn'}` }, st)
        ),
        d.linkedBillTitle ? el('div', { style: { marginBottom: '4px' } }, el('span', { class: 'pill ok' }, `Tagihan: ${d.linkedBillTitle}`)) : null,
        el('div', { style: { fontSize: '18px', fontWeight: '800', color: 'var(--emerald-900)' } }, formatRp(d.nominal || rec.nominal)),
        el('div', { class: 'card-meta' }, `${d.waliNama || rec.updatedBy} • ${d.rekeningTujuan || ''} • ${d.tanggal || rec.dateIso}`),
        (staff && st === 'Menunggu') ? el('div', { class: 'btn-row' },
          el('button', { class: 'btn btn-sm btn-primary', onClick: async () => {
            try {
              const payNom = Math.max(0, Math.round(Number(d.nominal || rec.nominal || 0)));
              await upsertOp(COLS.KIRIMAN, rec.docKey || rec._id, { ...rec, status: 'Diterima' }, {
                ...d,
                status: 'Diterima',
                sudahMasukRekening: true,
                tanggalKonfirmasi: todayIso(),
                verifikasiOleh: state.profile.fullName
              });
              const linkedBill = findLinkedBill(state, d);
              if (linkedBill) {
                const { d: bd, total: billTotal, terbayar: oldPaid } = getBillAmounts(linkedBill);
                const newPaid = Math.min(billTotal, oldPaid + payNom);
                const nextStatus = newPaid >= billTotal && billTotal > 0 ? 'Lunas' : 'Sebagian';
                await upsertOp(COLS.BILLS, billKeyOf(linkedBill), { ...linkedBill, status: nextStatus }, {
                  ...bd,
                  terbayar: newPaid,
                  status: nextStatus,
                  statusVerifikasi: 'DITERIMA',
                  verifikasiOleh: state.profile.fullName
                });
                toast(`Kiriman Diterima & tagihan diperbarui: ${nextStatus}.`);
              } else {
                toast('Kiriman diverifikasi Diterima.');
              }
            } catch (err) { toast(err.message || 'Gagal memverifikasi kiriman.', true); }
          } }, 'Terima'),
          el('button', { class: 'btn btn-sm btn-danger', onClick: async () => {
            try {
              await upsertOp(COLS.KIRIMAN, rec.docKey || rec._id, { ...rec, status: 'Ditolak' }, {
                ...d,
                status: 'Ditolak',
                verifikasiOleh: state.profile.fullName
              });
              const linkedBill = findLinkedBill(state, d);
              if (linkedBill) {
                const bd = recPayload(linkedBill);
                await upsertOp(COLS.BILLS, billKeyOf(linkedBill), { ...linkedBill }, {
                  ...bd,
                  statusVerifikasi: 'DITOLAK',
                  verifikasiOleh: state.profile.fullName
                });
              }
              toast('Kiriman ditolak.');
            } catch (err) { toast(err.message || 'Gagal menolak kiriman.', true); }
          } }, 'Tolak')
        ) : null
      );
    }) : [el('div', { class: 'empty-box' }, 'Belum ada transaksi kiriman uang.')])
  ];
}

export function renderDanaSummary(state) {
  const sum = (col) => (state.data[col] || []).reduce((acc, r) => acc + Number(r.nominal || 0), 0);
  const items = [
    ['Kas / Transaksi Umum', sum(COLS.TX)],
    ['Penerimaan Zakat', sum(COLS.ZAKAT_IN)],
    ['Penyaluran Zakat', sum(COLS.ZAKAT_OUT)],
    ['Shodaqoh', sum(COLS.SHODAQOH)],
    ['Donasi Pembangunan', sum(COLS.DEV_DON)],
    ['Pengeluaran Pembangunan', sum(COLS.DEV_EXP)]
  ];
  return [
    el('div', { class: 'grid-2' },
      items.map(([label, val]) => el('div', { class: 'stat-tile' },
        el('span', { class: 'stat-label' }, label),
        el('span', { class: 'stat-value', style: { fontSize: '16px' } }, formatRp(val))
      ))
    ),
    el('div', { class: 'notice info' }, 'Data keuangan selalu sinkron real-time antara aplikasi Android dan Web App iPhone sesuai hak akses peran Anda.')
  ];
}

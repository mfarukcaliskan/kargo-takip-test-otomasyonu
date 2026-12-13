'use strict';
const $ = (id) => document.getElementById(id);

function mesaj(metin, tur) {
  const m = $('mesaj');
  m.textContent = metin || '';
  m.className = tur || '';
}

async function api(yol, yontem = 'GET', veri = null) {
  const secenek = { method: yontem, headers: {} };
  if (veri) {
    secenek.headers['Content-Type'] = 'application/x-www-form-urlencoded';
    secenek.body = new URLSearchParams(veri).toString();
  }
  const cevap = await fetch(yol, secenek);
  const govde = await cevap.json().catch(() => ({}));
  if (!cevap.ok) throw new Error(govde.hata || ('HTTP ' + cevap.status));
  return govde;
}

function liste(id, ogeler, olustur) {
  const ul = $(id);
  ul.innerHTML = '';
  ogeler.forEach((o) => {
    const li = document.createElement('li');
    olustur(li, o);
    ul.appendChild(li);
  });
}

function dugme(metin, sinif, tikla, veriAdi, veriDegeri) {
  const b = document.createElement('button');
  b.type = 'button';
  b.textContent = metin;
  b.className = sinif;
  if (veriAdi) b.dataset[veriAdi] = veriDegeri;
  b.addEventListener('click', tikla);
  return b;
}

async function islem(is, basari) {
  try {
    await is();
    if (basari) mesaj(basari, 'basari');
  } catch (h) {
    mesaj(h.message, 'hata');
  }
}

let ben = null;

function goster(giris) {
  $('girisBolumu').hidden = giris;
  $('cikisBtn').hidden = !giris;
  $('musteriBolumu').hidden = !(giris && ben.rol === 'MUSTERI');
  $('gorevliBolumu').hidden = !(giris && (ben.rol === 'GOREVLI' || ben.rol === 'YONETICI'));
  $('kullaniciBilgi').textContent = giris ? ben.ad + ' (' + ben.rol + ')' : '';
}

async function yenile() {
  if (!ben) return;
  if (ben.rol === 'MUSTERI') {
    const hesap = await api('/api/ben');
    $('bakiye').textContent = hesap.bakiye;
    await Promise.all([urunleriYukle(), sepetiYukle(), siparisleriYukle(), kargolariYukle(), bildirimleriYukle()]);
  } else {
    await Promise.all([bekleyenleriYukle(), gorevliKargolariYukle()]);
  }
}

async function urunleriYukle() {
  const urunler = await api('/api/urunler?ara=' + encodeURIComponent($('ara').value));
  liste('urunListesi', urunler, (li, u) => {
    li.className = 'urun';
    li.dataset.id = u.id;
    li.append(`${u.ad} — ${u.fiyat} TL (${u.agirlikKg} kg) `);
    li.append(dugme('Sepete ekle', 'sepete-ekle', () => islem(async () => {
      await api('/api/sepet', 'POST', { urunId: u.id, adet: 1 });
      await sepetiYukle();
    }, u.ad + ' sepete eklendi.'), 'id', u.id));
  });
}

async function sepetiYukle() {
  const s = await api('/api/sepet');
  liste('sepetListesi', s.kalemler, (li, k) => {
    li.className = 'sepet-kalemi';
    li.append(`${k.ad} x${k.adet} — ${k.tutar} TL `);
    li.append(dugme('Çıkar', 'sepetten-cikar', () => islem(async () => {
      await api('/api/sepet/' + k.urunId, 'DELETE');
      await sepetiYukle();
    }), 'id', k.urunId));
  });
  $('sepetUrun').textContent = s.urunTutari;
  $('sepetKargo').textContent = s.kargoUcreti;
  $('sepetToplam').textContent = s.genelToplam;
}

async function siparisleriYukle() {
  const s = await api('/api/siparisler');
  liste('siparisListesi', s, (li, o) => {
    li.className = 'siparis';
    li.dataset.numara = o.numara;
    li.textContent = `${o.numara} · ${o.ozet} · ${o.genelToplam} TL · ${o.durumBasligi}` +
      (o.takipNumarasi ? ' · Takip: ' + o.takipNumarasi : '');
  });
}

async function kargolariYukle() {
  const k = await api('/api/kargolarim');
  liste('kargoListesi', k, (li, o) => {
    li.className = 'kargo';
    li.dataset.takip = o.takipNumarasi;
    li.textContent = `${o.takipNumarasi} · ${o.durumBasligi} · kod: ${o.takipKodu}`;
  });
}

async function bildirimleriYukle() {
  const b = await api('/api/bildirimler');
  liste('bildirimListesi', b, (li, o) => { li.className = 'bildirim'; li.textContent = `${o.zaman} — ${o.mesaj}`; });
}

async function bekleyenleriYukle() {
  const s = await api('/api/gorevli/siparisler');
  liste('bekleyenSiparisler', s, (li, o) => {
    li.className = 'bekleyen-siparis';
    li.dataset.numara = o.numara;
    li.append(`${o.numara} · ${o.musteri} · ${o.ozet} · ${o.genelToplam} TL `);
    li.append(dugme('Kabul et', 'kabul-btn', () => islem(async () => {
      await api(`/api/gorevli/siparisler/${o.numara}/kabul`, 'POST', {});
      await yenile();
    }, o.numara + ' kabul edildi.'), 'numara', o.numara));
    li.append(dugme('Reddet', 'red-btn', () => islem(async () => {
      await api(`/api/gorevli/siparisler/${o.numara}/red`, 'POST', {});
      await yenile();
    }, o.numara + ' reddedildi.'), 'numara', o.numara));
  });
}

async function gorevliKargolariYukle() {
  const k = await api('/api/gorevli/kargolar');
  liste('gorevliKargolar', k, (li, o) => {
    li.className = 'gorevli-kargo';
    li.dataset.takip = o.takipNumarasi;
    li.append(`${o.takipNumarasi} · ${o.icerik} · `);
    const durum = document.createElement('span');
    durum.className = 'kargo-durum';
    durum.textContent = o.durumBasligi;
    li.append(durum);
    if (o.durum !== 'TESLIM_EDILDI') {
      const kod = document.createElement('input');
      kod.className = 'teslim-kodu';
      kod.placeholder = 'Teslim kodu';
      const alan = document.createElement('input');
      alan.className = 'teslim-alan';
      alan.placeholder = 'Teslim alan';
      li.append(' ', kod, alan, dugme('İlerlet', 'ilerlet-btn', () => islem(async () => {
        await api(`/api/gorevli/kargolar/${o.takipNumarasi}/ilerlet`, 'POST',
          { teslimKodu: kod.value, teslimAlan: alan.value });
        await yenile();
      }, o.takipNumarasi + ' ilerletildi.'), 'takip', o.takipNumarasi));
    }
  });
}

$('girisFormu').addEventListener('submit', (e) => {
  e.preventDefault();
  islem(async () => {
    ben = await api('/api/giris', 'POST', { kullaniciAdi: $('kullaniciAdi').value, parola: $('parola').value });
    goster(true);
    await yenile();
  }, 'Giriş başarılı.');
});

$('cikisBtn').addEventListener('click', () => islem(async () => {
  await api('/api/cikis', 'POST', {});
  ben = null;
  goster(false);
}, 'Çıkış yapıldı.'));

$('araBtn').addEventListener('click', () => islem(urunleriYukle));

$('siparisVerBtn').addEventListener('click', () => islem(async () => {
  const s = await api('/api/siparis', 'POST', { adres: $('siparisAdres').value });
  await yenile();
  mesaj(`${s.numara} siparişi alındı. Toplam ${s.genelToplam} TL.`, 'basari');
}));

$('takipFormu').addEventListener('submit', (e) => {
  e.preventDefault();
  islem(async () => {
    $('takipSonuc').hidden = true;
    const no = $('takipNo').value.trim().replace(/^takip\//i, '');
    if (!no) throw new Error('Takip numarasını girin (örn. TK-1001).');
    const t = await api(`/api/takip/${encodeURIComponent(no)}?kod=${encodeURIComponent($('takipKod').value)}`);
    $('takipDurum').textContent = t.takipNumarasi + ' — ' + t.durumBasligi;
    $('takipGonderici').textContent = t.gonderici;
    $('takipAlici').textContent = t.alici;
    $('takipTelefon').textContent = t.aliciTelefon;
    $('takipTahmin').textContent = t.tahminiTeslimat;
    liste('hareketListesi', t.hareketler, (li, h) => { li.className = 'hareket'; li.textContent = `${h.zaman} · ${h.durum} · ${h.aciklama}`; });
    $('takipSonuc').hidden = false;
  }, 'Takip bilgisi bulundu.');
});

goster(false);

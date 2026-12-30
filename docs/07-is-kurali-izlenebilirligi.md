# İş Kuralı İzlenebilirliği

Her iş kuralının kodda nerede uygulandığını ve hangi testin onu denetlediğini gösterir. Kuralların tam metni:
[İş Analizi §8](01-is-analiz-dokumani.md#8-iş-kuralları).

**Nasıl okunur?** Kod sütunu kuralın uygulandığı `Sınıf.metot`, test sütunu kural bozulursa kırmızıya dönen testtir. Sınıflar
`backend/src/main` ve `backend/src/test` altındadır; adıyla aranabilir.

| Kural | Özet | Kod | Test |
|---|---|---|---|
| BR-01 | VKN/TCKN geçerli ve benzersiz | `TaxIdValidator.validate`<br>`PartyService.create` | `TaxIdValidatorTest.gecersiz_vkn`<br>`PartyIntegrationTest.ayni_vkn_ile_ikinci_kayit_409_doner` |
| BR-02 | Onaylı fatura düzenlenemez | `InvoiceService.requireDraft` | `InvoiceRuleIntegrationTest.onayli_fatura_duzenlenemez_ve_silinemez` |
| BR-03 | Fatura numarası 16 karakter, boşluksuz | `InvoiceSeries.next` | `InvoiceRuleIntegrationTest.fatura_numaralari_seri_icinde_bosluksuz_ilerler` |
| BR-04 | Tarih, serideki son faturadan önce olamaz | `InvoiceApprovalService.seriesFor` | `InvoiceIntegrationTest.seri_icinde_onceki_tarihli_fatura_onaylanamaz_ve_yetersiz_stok` |
| BR-05 | İrsaliyeden 7 gün sonra uyarı | `InvoiceApprovalService.warnIfLateAfterDespatch` | `InvoiceRuleIntegrationTest.irsaliyeden_yedi_gunden_sonra_kesilen_faturaya_uyari_dusulur` |
| BR-06 | e-Fatura / e-Arşiv seçimi onay anında | `InvoiceApprovalService.approve`<br>`InvoiceApprovalService.profileFor` | `InvoiceIntegrationTest.mukellef_olmayana_earsiv_kesilir_iptalde_stok_ve_cari_geri_alinir`<br>`TaxpayerStatusIntegrationTest.sorgu_yanitsiz_kalirsa_fatura_taslak_kalir_e_arsive_dusmez` |
| BR-07 | Satır bazında 2 hane yuvarlama | `InvoiceCalculator.calculate` | `InvoiceCalculatorTest.iskonto_ve_kdv_satir_bazinda_hesaplanir`<br>`InvoiceCalculatorTest.yarim_kurus_yukari_yuvarlanir` |
| BR-08 | Dövizde kur zorunlu, TL karşılığı tutulur | `InvoiceService.applyRequest`<br>`PaymentService.create` | `InvoiceRuleIntegrationTest.dovizli_faturada_kur_zorunludur_cariye_tl_karsiligi_yazilir` |
| BR-09 | Hareket silinmez, ters kayıt yazılır | `PartyService.reverseInvoice`<br>`StockService.reverseInvoiceMovements` | `InvoiceIntegrationTest.mukellef_olmayana_earsiv_kesilir_iptalde_stok_ve_cari_geri_alinir` |
| BR-10 | Kapama fatura tutarını aşamaz | `PaymentAllocationService.allocate` | `FinanceIntegrationTest.nakit_tahsilat_faturalara_kapanir_fazla_kapama_reddedilir_iptal_geri_alir`<br>`PaymentProtectionIntegrationTest.es_zamanli_iki_kapama_fis_tutarini_asamaz` |
| BR-11 | 8 günde yanıtlanmayan ticari fatura kabul sayılır | `InboxDecisionService.autoAcceptExpired`<br>`InvoiceLifecycleService.autoAcceptExpiredSales` | `InboxIntegrationTest.suresi_dolan_ticari_fatura_otomatik_kabul_edilir_ve_xxe_reddedilir` |
| BR-12 | Aynı belge ikinci kez alınamaz | `InboxCheckService.run` | `InboxIntegrationTest.kagit_fatura_dosya_ekiyle_girilir_ve_ayni_numara_mukerrer_isaretlenir` |
| BR-13 | Limit üstü gelen fatura yönetici onayına gider | `JbpmApprovalWorkflow.onAccept` | `InboxIntegrationTest.onay_limiti_ustu_belge_yonetici_onayina_gider`<br>`InboxProcessIntegrationTest.limit_dahil_muhasebe_kabulu_yonetici_adimini_atlar` |
| BR-14 | Stok eksiye düşemez (parametre) | `StockService.ensureAvailable` | `StockServiceTest.depodaki_miktardan_fazla_cikis_engellenir`<br>`StockServiceTest.negatif_stoga_izin_parametresi_acikken_kontrol_yapilmaz` |
| BR-15 | Pasif cari veya ürünle belge düzenlenemez | `PartyService.requireForDocument`<br>`ProductService.requireActive` | `InvoiceRuleIntegrationTest.pasif_urun_veya_cariyle_fatura_kesilemez` |
| BR-16 | Risk limiti aşımında uyarı veya engel | `PartyService.riskAfter` | `PartyServiceTest.risk_hesabi_limit_asimini_ve_kullanilabilir_riski_dogru_verir`<br>`ChequeCurrencyRiskIntegrationTest.doviz_cekinin_riski_tl_karsiligiyla_hesaplanir_ve_limit_asimini_gosterir` |
| BR-17 | e-Arşiv iptal süresi | `InvoiceCancellationService.requireArchiveCancelWindow` | `InvoiceIntegrationTest.earsiv_iptal_suresi_dolunca_iptal_edilemez` |
| BR-23 | Parametre geçerlilik tarihiyle değişir | `ParameterService.get`<br>`ParameterAdminService.update` | `ParameterIntegrationTest.ileri_tarihli_deger_bugunu_ve_eski_belgeleri_etkilemez`<br>`ParameterIntegrationTest.yalniz_yonetici_degistirir_tur_aralik_ve_gecmis_tarih_denetlenir` |
| BR-24 | İtirazlı faturaya hatırlatma gitmez | `ReminderService.reasonNotToSend` | `EmailIntegrationTest.vade_hatirlatma_taslagi_onaysiz_gitmez_itirazli_faturaya_gonderilmez` |
| BR-25 | Temel e-Fatura reddi itiraz bilgisi ister | `InboxDecisionService.recordObjection` | `InboxIntegrationTest.temel_fatura_reddi_sistem_disi_itiraz_bilgisi_ister` |
| BR-26 | Limit üstü faturayı hazırlayan onaylayamaz | `InvoiceApprovalService.requireSecondPerson` | `InvoiceIntegrationTest.limit_ustu_faturayi_hazirlayan_onaylayamaz` |
| BR-27 | Kur farkı ayrı satır, karar muhasebenin | `ExchangeDifferenceService.post`<br>`ExchangeDifferenceService.decide` | `ExchangeDifferenceIntegrationTest.yuksek_kurdan_tahsilatta_fark_ayri_satir_yazilir_ve_cari_tl_sifirlanir`<br>`ExchangeDifferenceIntegrationTest.fatura_gerekmiyorsa_gerekce_zorunludur_ve_karar_bir_kez_verilir` |
| BR-28 | Depo rolü bakiye, risk ve tutar görmez | `PartyService.get` | `PartyIntegrationTest.muhasebe_cari_olusturur_detayda_adres_iletisim_ve_sifir_bakiye_gorunur`<br>`EmailIntegrationTest.is_listesi_depo_rolune_tutar_gostermez` |
| BR-29 | Tarihi geçen parti | `LotService.allocate`<br>`LotService.allowSale` | `LotIntegrationTest.stt_gecen_satilamaz_tett_gecen_yonetici_karariyla_satilir` |
| BR-30 | Girişte parti ve tarih zorunlu | `LotService.receive` | `LotIntegrationTest.partisiz_hareket_kaydedilemez_takipsiz_urun_eskisi_gibi_calisir`<br>`LotIntegrationTest.ayni_partinin_iki_tarihi_olamaz_ve_stoktayken_takip_degismez` |
| BR-31 | Transferde yalnızca sayılan miktar girer | `TransferService.receive`<br>`TransferService.explain` | `TransferIntegrationTest.eksik_teslim_aciklanana_kadar_acik_kalir_sonra_fire_yazilir` |
| BR-33 | Kendi şubesine sevk irsaliyesi | `TransferService.ship` | `TransferIntegrationTest.merkezden_dagitim_onaysiz_baslar_irsaliyesiz_cikis_yapilamaz` |

BR-18–BR-22 ve BR-32 numaraları kullanılmadı.

## Örnek: bir kuralı baştan sona izlemek (BR-26)

1. **Kural:** 50.000 TL üstündeki satış faturasını hazırlayan kişi onaylayamaz.
2. **Değer:** `invoice.selfApprovalLimitTry` parametresi; yönetici Parametre Merkezi'nden değiştirir.
3. **Kod:** Onay sırasında `requireSecondPerson` çalışır; tutar limiti aşıyorsa ve onaylayan, taslağı hazırlayan veya son
   düzenleyen kişiyse `403` döner. Mesajda kural numarası yazar.
4. **Test:** `limit_ustu_faturayi_hazirlayan_onaylayamaz` önce hazırlayanla dener ve ret bekler, sonra başka bir yetkiliyle onaylar.

## Tablo nasıl güncel kalıyor?

`BusinessRuleDocsTest` her derlemede çalışır ve şu durumlarda kırmızı olur:

- kodda geçen bir kural iş analizinde veya bu tabloda yoksa,
- tablodaki bir sınıf ya da metot silinmiş veya adı değişmişse,
- bir kuralın kod veya test sütunu boşsa.

Test, metodun var olduğunu denetler; kuralı gerçekten sınadığını denetleyemez. Yeni kural eklerken testi okuyup yazmak gerekir.

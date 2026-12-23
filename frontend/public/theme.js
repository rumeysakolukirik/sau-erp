// Kayıtlı tema, sayfa çizilmeden önce uygulanır; koyu temada açılışta beyaz ekran görünmez.
try {
  if (localStorage.getItem('erp-theme') === 'dark') document.documentElement.dataset.theme = 'dark';
} catch {
  // tarayıcı depolamaya izin vermiyorsa açık tema kalır
}

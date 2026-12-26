import { lazy } from 'react';
import { Route, Routes } from 'react-router-dom';
import Layout from './components/Layout.jsx';

// Her sayfa ayrı pakettir; menüden açılınca indirilir. Beklerken Layout'taki Suspense iskeleti görünür.
const Dashboard = lazy(() => import('./pages/Dashboard.jsx'));
const DefinitionsPage = lazy(() => import('./pages/definitions/DefinitionsPage.jsx'));
const NotFound = lazy(() => import('./pages/NotFound.jsx'));
const MigrationPage = lazy(() => import('./pages/migration/MigrationPage.jsx'));
const ReportsPage = lazy(() => import('./pages/reports/ReportsPage.jsx'));
const PartyDetailPage = lazy(() => import('./pages/parties/PartyDetailPage.jsx'));
const PartyFormPage = lazy(() => import('./pages/parties/PartyFormPage.jsx'));
const PartyListPage = lazy(() => import('./pages/parties/PartyListPage.jsx'));
const DespatchDetailPage = lazy(() => import('./pages/despatch/DespatchDetailPage.jsx'));
const RadarPage = lazy(() => import('./pages/radar/RadarPage.jsx'));
const AccountStatementPage = lazy(() => import('./pages/finance/AccountStatementPage.jsx'));
const AccountsPage = lazy(() => import('./pages/finance/AccountsPage.jsx'));
const AgingPage = lazy(() => import('./pages/finance/AgingPage.jsx'));
const ChequesPage = lazy(() => import('./pages/finance/ChequesPage.jsx'));
const PaymentDetailPage = lazy(() => import('./pages/finance/PaymentDetailPage.jsx'));
const PaymentFormPage = lazy(() => import('./pages/finance/PaymentFormPage.jsx'));
const PaymentListPage = lazy(() => import('./pages/finance/PaymentListPage.jsx'));
const InboxDetailPage = lazy(() => import('./pages/inbox/InboxDetailPage.jsx'));
const InboxListPage = lazy(() => import('./pages/inbox/InboxListPage.jsx'));
const InboxMailPage = lazy(() => import('./pages/inbox/InboxMailPage.jsx'));
const InboxManualPage = lazy(() => import('./pages/inbox/InboxManualPage.jsx'));
const InboxReceivePage = lazy(() => import('./pages/inbox/InboxReceivePage.jsx'));
const InvoiceDetailPage = lazy(() => import('./pages/invoices/InvoiceDetailPage.jsx'));
const InvoiceFormPage = lazy(() => import('./pages/invoices/InvoiceFormPage.jsx'));
const InvoiceListPage = lazy(() => import('./pages/invoices/InvoiceListPage.jsx'));
const DespatchFormPage = lazy(() => import('./pages/despatch/DespatchFormPage.jsx'));
const DespatchListPage = lazy(() => import('./pages/despatch/DespatchListPage.jsx'));
const BranchSalesPage = lazy(() => import('./pages/transfer/BranchSalesPage.jsx'));
const TransferDetailPage = lazy(() => import('./pages/transfer/TransferDetailPage.jsx'));
const TransferFormPage = lazy(() => import('./pages/transfer/TransferFormPage.jsx'));
const TransfersPage = lazy(() => import('./pages/transfer/TransfersPage.jsx'));
const LotsPage = lazy(() => import('./pages/stock/LotsPage.jsx'));
const ProductDetailPage = lazy(() => import('./pages/stock/ProductDetailPage.jsx'));
const ProductFormPage = lazy(() => import('./pages/stock/ProductFormPage.jsx'));
const ProductListPage = lazy(() => import('./pages/stock/ProductListPage.jsx'));
const StockOperationsPage = lazy(() => import('./pages/stock/StockOperationsPage.jsx'));
const StockStatusPage = lazy(() => import('./pages/stock/StockStatusPage.jsx'));
const WarehousesPage = lazy(() => import('./pages/stock/WarehousesPage.jsx'));
const TracePage = lazy(() => import('./pages/trace/TracePage.jsx'));
const EmailsPage = lazy(() => import('./pages/system/EmailsPage.jsx'));
const NotificationsPage = lazy(() => import('./pages/system/NotificationsPage.jsx'));
const ParametersPage = lazy(() => import('./pages/system/ParametersPage.jsx'));

export default function App() {
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route index element={<Dashboard />} />
        <Route path="cari" element={<PartyListPage />} />
        <Route path="cari/yeni" element={<PartyFormPage />} />
        <Route path="cari/:id" element={<PartyDetailPage />} />
        <Route path="cari/:id/duzenle" element={<PartyFormPage />} />
        <Route path="stok/urunler" element={<ProductListPage />} />
        <Route path="stok/urunler/yeni" element={<ProductFormPage />} />
        <Route path="stok/urunler/:id" element={<ProductDetailPage />} />
        <Route path="stok/urunler/:id/duzenle" element={<ProductFormPage />} />
        <Route path="stok/depolar" element={<WarehousesPage />} />
        <Route path="stok/partiler" element={<LotsPage />} />
        <Route path="stok/transferler" element={<TransfersPage />} />
        <Route path="stok/transferler/yeni" element={<TransferFormPage />} />
        <Route path="stok/transferler/:id" element={<TransferDetailPage />} />
        <Route path="stok/gun-sonu" element={<BranchSalesPage />} />
        <Route path="stok/durum" element={<StockStatusPage />} />
        <Route path="stok/islemler" element={<StockOperationsPage />} />
        <Route path="faturalar" element={<InvoiceListPage />} />
        <Route path="faturalar/yeni" element={<InvoiceFormPage />} />
        <Route path="faturalar/:id" element={<InvoiceDetailPage />} />
        <Route path="faturalar/:id/duzenle" element={<InvoiceFormPage />} />
        <Route path="gelen-kutusu" element={<InboxListPage />} />
        <Route path="gelen-kutusu/e-fatura" element={<InboxReceivePage />} />
        <Route path="gelen-kutusu/posta" element={<InboxMailPage />} />
        <Route path="gelen-kutusu/yeni" element={<InboxManualPage />} />
        <Route path="gelen-kutusu/:id" element={<InboxDetailPage />} />
        <Route path="finans/fisler" element={<PaymentListPage />} />
        <Route path="finans/fisler/yeni" element={<PaymentFormPage />} />
        <Route path="finans/fisler/:id" element={<PaymentDetailPage />} />
        <Route path="finans/hesaplar" element={<AccountsPage />} />
        <Route path="finans/hesaplar/:id" element={<AccountStatementPage />} />
        <Route path="finans/cekler" element={<ChequesPage />} />
        <Route path="finans/yaslandirma" element={<AgingPage />} />
        <Route path="irsaliyeler" element={<DespatchListPage />} />
        <Route path="irsaliyeler/yeni" element={<DespatchFormPage />} />
        <Route path="irsaliyeler/:id" element={<DespatchDetailPage />} />
        <Route path="irsaliyeler/:id/duzenle" element={<DespatchFormPage />} />
        <Route path="iz/cari/:id" element={<TracePage path={(p) => `/trace/parties/${p.id}/balance`} />} />
        <Route path="iz/stok/:id" element={<TracePage path={(p) => `/trace/products/${p.id}/stock`} />} />
        <Route path="iz/maliyet/:id" element={<TracePage path={(p) => `/trace/products/${p.id}/cost`} />} />
        <Route path="iz/kar/:groupBy/:id" element={<TracePage path={(p) => `/trace/margins/${p.groupBy}/${p.id}`} />} />
        <Route path="radar" element={<RadarPage />} />
        <Route path="raporlar" element={<ReportsPage />} />
        <Route path="veri-gecisi" element={<MigrationPage />} />
        <Route path="e-postalar" element={<EmailsPage />} />
        <Route path="bildirimler" element={<NotificationsPage />} />
        <Route path="parametreler" element={<ParametersPage />} />
        <Route path="tanimlar" element={<DefinitionsPage />} />
        <Route path="*" element={<NotFound />} />
      </Route>
    </Routes>
  );
}

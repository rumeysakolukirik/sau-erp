import { Route, Routes } from 'react-router-dom';
import Layout from './components/Layout.jsx';
import Dashboard from './pages/Dashboard.jsx';
import DefinitionsPage from './pages/definitions/DefinitionsPage.jsx';
import NotFound from './pages/NotFound.jsx';
import MigrationPage from './pages/migration/MigrationPage.jsx';
import ReportsPage from './pages/reports/ReportsPage.jsx';
import PartyDetailPage from './pages/parties/PartyDetailPage.jsx';
import PartyFormPage from './pages/parties/PartyFormPage.jsx';
import PartyListPage from './pages/parties/PartyListPage.jsx';
import DespatchDetailPage from './pages/despatch/DespatchDetailPage.jsx';
import RadarPage from './pages/radar/RadarPage.jsx';
import AccountStatementPage from './pages/finance/AccountStatementPage.jsx';
import AccountsPage from './pages/finance/AccountsPage.jsx';
import AgingPage from './pages/finance/AgingPage.jsx';
import ChequesPage from './pages/finance/ChequesPage.jsx';
import PaymentDetailPage from './pages/finance/PaymentDetailPage.jsx';
import PaymentFormPage from './pages/finance/PaymentFormPage.jsx';
import PaymentListPage from './pages/finance/PaymentListPage.jsx';
import InboxDetailPage from './pages/inbox/InboxDetailPage.jsx';
import InboxListPage from './pages/inbox/InboxListPage.jsx';
import InboxMailPage from './pages/inbox/InboxMailPage.jsx';
import InboxManualPage from './pages/inbox/InboxManualPage.jsx';
import InboxReceivePage from './pages/inbox/InboxReceivePage.jsx';
import InvoiceDetailPage from './pages/invoices/InvoiceDetailPage.jsx';
import InvoiceFormPage from './pages/invoices/InvoiceFormPage.jsx';
import InvoiceListPage from './pages/invoices/InvoiceListPage.jsx';
import DespatchFormPage from './pages/despatch/DespatchFormPage.jsx';
import DespatchListPage from './pages/despatch/DespatchListPage.jsx';
import BranchSalesPage from './pages/transfer/BranchSalesPage.jsx';
import TransferDetailPage from './pages/transfer/TransferDetailPage.jsx';
import TransferFormPage from './pages/transfer/TransferFormPage.jsx';
import TransfersPage from './pages/transfer/TransfersPage.jsx';
import LotsPage from './pages/stock/LotsPage.jsx';
import ProductDetailPage from './pages/stock/ProductDetailPage.jsx';
import ProductFormPage from './pages/stock/ProductFormPage.jsx';
import ProductListPage from './pages/stock/ProductListPage.jsx';
import StockOperationsPage from './pages/stock/StockOperationsPage.jsx';
import StockStatusPage from './pages/stock/StockStatusPage.jsx';
import WarehousesPage from './pages/stock/WarehousesPage.jsx';
import EmailsPage from './pages/system/EmailsPage.jsx';
import NotificationsPage from './pages/system/NotificationsPage.jsx';
import ParametersPage from './pages/system/ParametersPage.jsx';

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

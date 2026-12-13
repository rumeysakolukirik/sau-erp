import { Route, Routes } from 'react-router-dom';
import Layout from './components/Layout.jsx';
import Dashboard from './pages/Dashboard.jsx';
import DefinitionsPage from './pages/definitions/DefinitionsPage.jsx';
import NotFound from './pages/NotFound.jsx';
import PartyDetailPage from './pages/parties/PartyDetailPage.jsx';
import PartyFormPage from './pages/parties/PartyFormPage.jsx';
import PartyListPage from './pages/parties/PartyListPage.jsx';

export default function App() {
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route index element={<Dashboard />} />
        <Route path="cari" element={<PartyListPage />} />
        <Route path="cari/yeni" element={<PartyFormPage />} />
        <Route path="cari/:id" element={<PartyDetailPage />} />
        <Route path="cari/:id/duzenle" element={<PartyFormPage />} />
        <Route path="tanimlar" element={<DefinitionsPage />} />
        <Route path="*" element={<NotFound />} />
      </Route>
    </Routes>
  );
}

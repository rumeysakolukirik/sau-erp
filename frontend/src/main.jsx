import React from 'react';
import ReactDOM from 'react-dom/client';
import { createBrowserRouter, RouterProvider } from 'react-router-dom';
import App from './App.jsx';
import { AuthProvider } from './context/AuthContext.jsx';
import './styles.css';

// Veri yönlendiricisi: sayfadan çıkışı durdurabilen useBlocker yalnızca bununla çalışır (UnsavedGuard)
const router = createBrowserRouter([{ path: '*', element: <AuthProvider><App /></AuthProvider> }]);

ReactDOM.createRoot(document.getElementById('root')).render(
  <React.StrictMode>
    <RouterProvider router={router} />
  </React.StrictMode>,
);

import React from 'react';
import ReactDOM from 'react-dom/client';
import './index.css';
import App from './App';
import { watchPhoneTables } from './utils/phoneTables';

const root = ReactDOM.createRoot(document.getElementById('root'));
watchPhoneTables(); // wide tables become cards on phones
root.render(
  <React.StrictMode>
    <App />
  </React.StrictMode>
);


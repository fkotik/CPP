import { Navigate, Route, Routes } from "react-router-dom";
import { AuthProvider } from "./auth/AuthProvider";
import RequireRole from "./auth/RequireRole";
import type { RoleCode } from "./auth/permissions";

import Login from "./pages/Login";
import Batches from "./pages/Batches";
import NewBatch from "./pages/NewBatch";
import Weighing from "./pages/Weighing";
import BatchPassport from "./pages/BatchPassport";
import VetRecord from "./pages/VetRecord";
import Slaughter from "./pages/Slaughter";
import Reports from "./pages/Reports";
import Users from "./pages/Users";

const VIEW: RoleCode[] = ["TECHNOLOGIST", "VET", "QC", "MANAGER"];

function App() {
  return (
    <AuthProvider>
      <Routes>
        <Route path="/" element={<Login />} />

        <Route
          path="/batches"
          element={
            <RequireRole roles={VIEW}>
              <Batches />
            </RequireRole>
          }
        />
        <Route
          path="/batches/:id"
          element={
            <RequireRole roles={VIEW}>
              <BatchPassport />
            </RequireRole>
          }
        />
        <Route
          path="/newbatch"
          element={
            <RequireRole roles={["TECHNOLOGIST"]}>
              <NewBatch />
            </RequireRole>
          }
        />
        <Route
          path="/weighing"
          element={
            <RequireRole roles={["TECHNOLOGIST"]}>
              <Weighing />
            </RequireRole>
          }
        />
        <Route
          path="/vet"
          element={
            <RequireRole roles={["VET"]}>
              <VetRecord />
            </RequireRole>
          }
        />
        <Route
          path="/slaughter"
          element={
            <RequireRole roles={["QC"]}>
              <Slaughter />
            </RequireRole>
          }
        />
        <Route
          path="/reports"
          element={
            <RequireRole roles={["MANAGER"]}>
              <Reports />
            </RequireRole>
          }
        />
        <Route
          path="/users"
          element={
            <RequireRole roles={["ADMIN"]}>
              <Users />
            </RequireRole>
          }
        />

        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </AuthProvider>
  );
}

export default App;

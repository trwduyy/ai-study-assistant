import React from "react";
import { Navigate } from "react-router-dom";

const RegisterPage: React.FC = () => {
    return (
        <Navigate
            to="/login"
            replace
            state={{
                notice: "Hệ thống không cho phép tự đăng ký. Tài khoản do Quản trị viên cấp."
            }}
        />
    );
};

export default RegisterPage;

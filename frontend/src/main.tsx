import ReactDOM from "react-dom/client";
import App from "./App";
import "./styles.css";

// 注意：不使用 React.StrictMode。其在开发模式下会刻意双调用 effect，
// 导致逐页 SSE/大纲/测验等「在 effect 中发起的副作用」被触发两次（内容重复）。
ReactDOM.createRoot(document.getElementById("root")!).render(<App />);

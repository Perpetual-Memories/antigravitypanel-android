package protocol

// AppUserAgent 是应用宝 PC 客户端内置浏览器（CefView）的 UA。
// 2.0.3 起扫码相关的 oauth / 二维码 / 长轮询 / exchange / login_buffer 都统一用它，
// 不能再用移动端 UA 或裸 Mozilla/5.0（见 微信扫码登录改进_2.0.3.md §2.1、§10）。
const AppUserAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
	"(KHTML, like Gecko) Chrome/144.0 CefView/1.0 (Windows; en-us) " +
	"YYBAppClient/5.10.8300.6980 Safari/537.36"

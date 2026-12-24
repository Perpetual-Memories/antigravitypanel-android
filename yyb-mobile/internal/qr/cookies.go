package qr

import (
	"net/http"
	"strings"
)

// appstoreDeviceCookies 对应 PC 2.0.3 的 appstoreDeviceCookies（§4.7）：
// 顺序固定为 guid、qimei36，后面 5 个 _qimei_* / yybClient-id 只在本地已有
// 完整设备画像（currentAppstoreProfile 命中同一 GUID）时才追加。Android 端
// 没有 PC 的磁盘设备画像，只发前两个稳定标识——不伪造画像 cookie。
func appstoreDeviceCookies(guid, qimei36 string) []*http.Cookie {
	cookies := make([]*http.Cookie, 0, 2)
	if guid = strings.TrimSpace(guid); guid != "" {
		cookies = append(cookies, &http.Cookie{Name: "guid", Value: guid, Path: "/"})
	}
	if qimei36 = strings.TrimSpace(qimei36); qimei36 != "" {
		cookies = append(cookies, &http.Cookie{Name: "qimei36", Value: qimei36, Path: "/"})
	}
	return cookies
}

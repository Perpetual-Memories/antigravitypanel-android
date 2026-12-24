package qr

import (
	"io"
	"net/http"
	"strings"
	"testing"
	"time"
)

func newTestGuard(now *time.Time, mutate func(*GuardConfig)) *Guard {
	cfg := GuardConfig{
		RecoveryCooldown: 300 * time.Second,
		BudgetWindow:     600 * time.Second,
		BudgetLimit:      3,
		CircuitThreshold: 3,
		CircuitOpen:      1800 * time.Second,
		Now:              func() time.Time { return *now },
	}
	if mutate != nil {
		mutate(&cfg)
	}
	return NewGuard(cfg)
}

func TestGuardRateLimitsQRAttemptsPerWindow(t *testing.T) {
	now := time.Date(2026, 12, 22, 8, 0, 0, 0, time.UTC)
	guard := newTestGuard(&now, nil)
	for i := 0; i < 3; i++ {
		if err := guard.AllowQR(); err != nil {
			t.Fatalf("attempt %d blocked: %v", i, err)
		}
	}
	err := guard.AllowQR()
	rateErr, ok := err.(*RateLimitError)
	if !ok || rateErr.Kind != "login_budget" {
		t.Fatalf("4th attempt err = %#v, want login_budget RateLimitError", err)
	}
	if rateErr.RetryAfter != 600*time.Second {
		t.Fatalf("RetryAfter = %v, want 600s", rateErr.RetryAfter)
	}
	if !strings.Contains(rateErr.Error(), "10 分钟") {
		t.Fatalf("message = %q, want readable wait", rateErr.Error())
	}
	// 推进 600s 后旧记录过期，可再次取码。
	now = now.Add(600 * time.Second)
	if err := guard.AllowQR(); err != nil {
		t.Fatalf("attempt after window blocked: %v", err)
	}
}

func TestGuardCooldownAfterRejectionThenCircuitOpen(t *testing.T) {
	now := time.Date(2026, 12, 22, 8, 0, 0, 0, time.UTC)
	guard := newTestGuard(&now, func(c *GuardConfig) { c.BudgetLimit = 100 })

	guard.NoteRejection()
	err := guard.AllowQR()
	rateErr, ok := err.(*RateLimitError)
	if !ok || rateErr.Kind != "cooldown" {
		t.Fatalf("after rejection err = %#v, want cooldown", err)
	}
	if rateErr.RetryAfter != 300*time.Second {
		t.Fatalf("RetryAfter = %v, want 300s", rateErr.RetryAfter)
	}
	now = now.Add(299 * time.Second)
	if err := guard.AllowQR(); err == nil {
		t.Fatal("attempt inside cooldown was allowed")
	}
	now = now.Add(2 * time.Second)
	if err := guard.AllowQR(); err != nil {
		t.Fatalf("attempt after cooldown blocked: %v", err)
	}

	// 连续 3 次拒绝触发 1800s 熔断；冷却 300s 过去后熔断仍在。
	guard.NoteRejection()
	guard.NoteRejection()
	guard.NoteRejection()
	now = now.Add(301 * time.Second)
	err = guard.AllowQR()
	rateErr, ok = err.(*RateLimitError)
	if !ok || rateErr.Kind != "circuit_open" {
		t.Fatalf("after 3 rejections err = %#v, want circuit_open", err)
	}
	if rateErr.RetryAfter < 1490*time.Second {
		t.Fatalf("RetryAfter = %v, want remaining circuit-open wait", rateErr.RetryAfter)
	}

	// 熔断到期后 AllowQR 放行，但 NoteSuccess 清零连续拒绝计数。
	now = now.Add(rateErr.RetryAfter)
	if err := guard.AllowQR(); err != nil {
		t.Fatalf("circuit should have expired: %v", err)
	}
	guard.NoteSuccess()
	guard.NoteRejection()
	if err := guard.AllowQR(); err == nil {
		t.Fatal("rejection should have re-armed 300s cooldown")
	} else if re, ok := err.(*RateLimitError); !ok || re.Kind != "cooldown" {
		t.Fatalf("err = %#v, want cooldown (not circuit_open) after NoteSuccess reset", err)
	}
}

func TestRejectionClassification(t *testing.T) {
	cases := []struct {
		name   string
		status int
		body   string
		want   bool
	}{
		{"http 403", 403, "", true},
		{"http 429", 429, "", true},
		{"frequent body", 200, "<html>访问过于频繁，请稍后再试</html>", true},
		{"forbidden json", 200, `{"msg":"Forbidden"}`, true},
		{"poll pending", 200, "window.wx_errcode=408;", false},
		{"poll user cancelled", 200, "window.wx_errcode=403;", false},
		{"normal page", 200, "<html>ok</html>", false},
	}
	for _, tc := range cases {
		got := classifyHTTPRejection(tc.status, []byte(tc.body)) != nil
		if got != tc.want {
			t.Errorf("%s: classify = %v, want %v", tc.name, got, tc.want)
		}
	}
}

func TestWaitFormatting(t *testing.T) {
	cases := []struct {
		d    time.Duration
		want string
	}{
		{0, "1 秒"},
		{400 * time.Millisecond, "1 秒"},
		{28 * time.Second, "28 秒"},
		{60 * time.Second, "1 分钟"},
		{298 * time.Second, "4 分 58 秒"},
	}
	for _, tc := range cases {
		if got := formatWaitCeil(tc.d); got != tc.want {
			t.Errorf("formatWaitCeil(%v) = %q, want %q", tc.d, got, tc.want)
		}
	}
}

func TestCreateSessionUsesPCIdentityHeadersAndCooldown(t *testing.T) {
	var captured *http.Request
	transport := roundTripFunc(func(req *http.Request) (*http.Response, error) {
		captured = req
		return &http.Response{
			StatusCode: http.StatusOK,
			Body:       io.NopCloser(strings.NewReader(`<img src="/connect/qrcode/QRUUID123" />`)),
			Header:     make(http.Header),
			Request:    req,
		}, nil
	})
	guard := NewGuard(GuardConfig{BudgetLimit: 10})
	client := &Client{timeout: 5 * time.Second, transport: transport, guard: guard}
	client.SetDevice(DeviceIdentity{
		GUID:    "0123456789abcdef0123456789abcdef",
		Qimei36: "0123456789abcdef01234567" + "3000" + "89abcdef",
	})
	sess, err := client.CreateSession(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	if captured == nil {
		t.Fatal("no request captured")
	}
	if got := captured.Header.Get("User-Agent"); got != PCUserAgent || got == "Mozilla/5.0" {
		t.Fatalf("User-Agent = %q, want PC app UA %q", got, PCUserAgent)
	}
	q := captured.URL.Query()
	if got := q.Get("state"); got != sess.ClientGUID || got != "0123456789abcdef0123456789abcdef" {
		t.Fatalf("state = %q, want device GUID", got)
	}
	if q.Get("fast_login") != "1" || q.Get("self_redirect") != "true" || q.Get("appid") != AppID {
		t.Fatalf("unexpected oauth query: %s", captured.URL.RawQuery)
	}
	if sess.Product != ProductAppstore || sess.State != sess.ClientGUID || sess.Qimei36 == "" {
		t.Fatalf("session missing device/product fields: %+v", sess)
	}
	if sess.Status != "pending" || sess.WXUUID != "QRUUID123" {
		t.Fatalf("unexpected session: %+v", sess)
	}

	// 上游 403 触发本地冷却；之后的取码请求不再发出。
	guard.NoteRejection()
	before := captured
	if _, err := client.CreateSession(t.Context()); err == nil {
		t.Fatal("expected cooldown error")
	} else if _, ok := err.(*RateLimitError); !ok {
		t.Fatalf("err = %T %v, want *RateLimitError", err, err)
	}
	if captured != before {
		t.Fatal("network request was sent during cooldown")
	}
}

func TestCreateSession403MarksRejection(t *testing.T) {
	transport := roundTripFunc(func(req *http.Request) (*http.Response, error) {
		return &http.Response{
			StatusCode: http.StatusForbidden,
			Body:       io.NopCloser(strings.NewReader("forbidden")),
			Header:     make(http.Header),
			Request:    req,
		}, nil
	})
	guard := NewGuard(GuardConfig{BudgetLimit: 10})
	client := &Client{timeout: 5 * time.Second, transport: transport, guard: guard}
	if _, err := client.CreateSession(t.Context()); err == nil {
		t.Fatal("expected rejection error")
	} else if _, ok := err.(*RejectionError); !ok {
		t.Fatalf("err = %T %v, want *RejectionError", err, err)
	}
	if err := guard.AllowQR(); err == nil {
		t.Fatal("guard did not enter cooldown after upstream 403")
	} else if re, ok := err.(*RateLimitError); !ok || re.Kind != "cooldown" {
		t.Fatalf("guard err = %#v, want cooldown", err)
	}
}

func TestCreateSessionRejectsUnsupportedProduct(t *testing.T) {
	client := &Client{guard: NewGuard(GuardConfig{})}
	if _, err := client.CreateSessionForProductWithDevice(t.Context(), "syzs", "", ""); err == nil {
		t.Fatal("expected unsupported scan channel error")
	}
}

func TestAppstoreDeviceCookies(t *testing.T) {
	cookies := appstoreDeviceCookies("guid-1", "qimei-1")
	if len(cookies) != 2 || cookies[0].Name != "guid" || cookies[1].Name != "qimei36" {
		t.Fatalf("unexpected cookies: %+v", cookies)
	}
	if cookies[0].Value != "guid-1" || cookies[1].Value != "qimei-1" {
		t.Fatalf("unexpected cookie values: %+v", cookies)
	}
	if got := appstoreDeviceCookies("", ""); len(got) != 0 {
		t.Fatalf("empty identity produced cookies: %+v", got)
	}
}

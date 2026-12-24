package qr

import (
	"bytes"
	"context"
	"crypto/rand"
	"encoding/base64"
	"encoding/hex"
	"errors"
	"fmt"
	"image"
	_ "image/gif"
	_ "image/jpeg"
	_ "image/png"
	"io"
	"net/http"
	"net/http/cookiejar"
	"net/url"
	"regexp"
	"strconv"
	"strings"
	"sync"
	"time"

	"yyb_go/internal/protocol"
)

const (
	AppID            = "wxd44977328b36e647"
	OAuthRedirectURI = "https://yybadaccess.3g.qq.com/pc_yyb/pcyyb_oauth?login_type=WX"
	OAuthScope       = "snsapi_login,snsapi_runtime_pcsdk"

	oauthEndpoint = "https://open.weixin.qq.com/connect/qrconnect"
	callbackURL   = "https://yybadaccess.3g.qq.com/pc_yyb/pcyyb_oauth"
	qrBase        = "https://open.weixin.qq.com/connect/qrcode/"
	longPollBase  = "https://long.open.weixin.qq.com/connect/l/qrconnect"

	// ProductAppstore 是默认（也是本 App 唯一使用）的扫码通道名。
	ProductAppstore = "appstore"

	// PC 2.0.3 应用宝内置浏览器 UA；不能再用移动端 / 裸 Mozilla/5.0，混用会露馅。
	PCUserAgent = protocol.AppUserAgent

	qrPollWait  = 35 * time.Second
	qrPollLimit = 40 * time.Second

	// QRCodeValidity 对应 PC 2.0.3 前端的二维码有效期 kN=120 秒：
	// 到点后无论轮询是否还在阻塞，都按「二维码已失效」处理，不再重新请求。
	QRCodeValidity = 120 * time.Second
	// qrPollErrorBackoff 是长轮询遇到读超时/连接中断后，视作 pending 前的短暂退避，
	// 对齐 PC 轮询循环的 1200ms 间隔，避免网络立即失败时热循环。
	qrPollErrorBackoff = 1 * time.Second
)

var (
	uuidRE = regexp.MustCompile(`/connect/qrcode/([^"'>\s]+)`)
	errRE  = regexp.MustCompile(`wx_errcode\s*=\s*(\d+)`)
	codeRE = regexp.MustCompile(`wx_code\s*=\s*'([^']*)'`)
)

type Session struct {
	Product       string
	ClientGUID    string
	Qimei36       string
	State         string
	ID            string
	WXUUID        string
	QRCodeURL     string
	CreatedAt     time.Time
	HTTPClient    *http.Client
	Jar           http.CookieJar
	AuthorizeCode string
	Credentials   *protocol.LoginBufferCredentials
	LoginBuffer   string
	Status        string
	Error         string
	authError     error
	mu            sync.Mutex
}

func (s *Session) Age() time.Duration { return time.Since(s.CreatedAt) }

type ImageResult struct {
	Session    *Session
	ImageBytes []byte
}

type PollResult struct {
	Status  string `json:"status"`
	ErrCode *int   `json:"errcode,omitempty"`
	Code    string `json:"-"`
	Message string `json:"-"`
}

type Client struct {
	timeout      time.Duration
	transport    http.RoundTripper
	loginBuffers *protocol.LoginBufferClient
	guard        *Guard

	deviceMu sync.RWMutex
	device   DeviceIdentity
}

func NewClient(timeout time.Duration) *Client {
	client, _ := NewClientWithProxy(timeout, "", false)
	return client
}

func NewClientWithProxy(timeout time.Duration, proxyValue string, fallbackDirect bool) (*Client, error) {
	return newClientWithGuard(timeout, proxyValue, fallbackDirect, defaultGuard)
}

func newClientWithGuard(timeout time.Duration, proxyValue string, fallbackDirect bool, guard *Guard) (*Client, error) {
	transport, err := protocol.NewHTTPTransport(proxyValue, fallbackDirect)
	if err != nil {
		return nil, err
	}
	if guard == nil {
		guard = defaultGuard
	}
	httpClient := &http.Client{Timeout: timeout, Transport: transport}
	return &Client{
		timeout:      timeout,
		transport:    transport,
		loginBuffers: protocol.NewLoginBufferClientWithHTTPClient(httpClient, timeout),
		guard:        guard,
	}, nil
}

// SetDevice 设置本客户端的默认设备身份（由 Kotlin 持久化后传入）。
func (c *Client) SetDevice(device DeviceIdentity) {
	c.deviceMu.Lock()
	c.device = device
	c.deviceMu.Unlock()
}

func (c *Client) defaultDevice() DeviceIdentity {
	c.deviceMu.RLock()
	defer c.deviceMu.RUnlock()
	return c.device
}

func (c *Client) activeGuard() *Guard {
	if c.guard != nil {
		return c.guard
	}
	return defaultGuard
}

func (c *Client) LoginBuffers() *protocol.LoginBufferClient { return c.loginBuffers }

func (c *Client) GetQRCodeImage(ctx context.Context) (ImageResult, error) {
	sess, err := c.CreateSession(ctx)
	if err != nil {
		return ImageResult{}, err
	}
	data, err := c.FetchQRCodeImage(ctx, sess)
	if err != nil {
		return ImageResult{}, err
	}
	return ImageResult{Session: sess, ImageBytes: data}, nil
}

// CreateSession 用默认 appstore 通道建会话，沿用 Client 上已解析好的设备身份。
func (c *Client) CreateSession(ctx context.Context) (*Session, error) {
	return c.CreateSessionForProductWithDevice(ctx, ProductAppstore, "", "")
}

// CreateSessionForProductWithDevice 对齐 PC 2.0.3 的入口签名。当前 Android 端只
// 实现了默认的 appstore 通道，其它 product 会明确报 unsupported scan channel。
func (c *Client) CreateSessionForProductWithDevice(ctx context.Context, product, guid, qimei36 string) (*Session, error) {
	if product == "" {
		product = ProductAppstore
	}
	if product != ProductAppstore {
		return nil, fmt.Errorf("unsupported scan channel: %s", product)
	}
	if err := c.activeGuard().AllowQR(); err != nil {
		return nil, err
	}
	// 只有两个参数都没给时才沿用客户端默认身份；显式传了其中一个时不能把
	// 另一台设备的 qimei36/guid 混搭过来。
	if strings.TrimSpace(guid) == "" && strings.TrimSpace(qimei36) == "" {
		base := c.defaultDevice()
		guid, qimei36 = base.GUID, base.Qimei36
	}
	device, err := ResolveDevice(guid, qimei36)
	if err != nil {
		return nil, err
	}
	jar, err := cookiejar.New(nil)
	if err != nil {
		return nil, err
	}
	hc := &http.Client{Timeout: c.timeout, Jar: jar, Transport: c.transport}
	query := url.Values{
		"appid":         {AppID},
		"redirect_uri":  {OAuthRedirectURI},
		"response_type": {"code"},
		"scope":         {OAuthScope},
		"state":         {device.GUID},
		"fast_login":    {"1"},
		"self_redirect": {"true"},
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, oauthEndpoint+"?"+query.Encode(), nil)
	if err != nil {
		return nil, err
	}
	applyBrowserHeaders(req, "https://open.weixin.qq.com/")
	resp, err := hc.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	body, _ := io.ReadAll(resp.Body)
	if rejection := classifyHTTPRejection(resp.StatusCode, body); rejection != nil {
		return nil, noteUpstreamRejection(c.activeGuard(), resp.StatusCode, body)
	}
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return nil, fmt.Errorf("WeChat QR login HTTP %d", resp.StatusCode)
	}
	m := uuidRE.FindStringSubmatch(string(body))
	if len(m) < 2 {
		return nil, fmt.Errorf("failed to parse WeChat QR uuid")
	}
	id, err := randomHex(16)
	if err != nil {
		return nil, err
	}
	wxuuid := m[1]
	return &Session{
		Product:    product,
		ClientGUID: device.GUID,
		Qimei36:    device.Qimei36,
		State:      device.GUID,
		ID:         id,
		WXUUID:     wxuuid,
		QRCodeURL:  qrBase + wxuuid,
		CreatedAt:  time.Now(),
		HTTPClient: hc,
		Jar:        jar,
		Status:     "pending",
	}, nil
}

// applyBrowserHeaders 按 PC 2.0.3 exchangeAppstore 的请求头补齐 CEF 浏览器特征。
func applyBrowserHeaders(req *http.Request, referer string) {
	req.Header.Set("User-Agent", PCUserAgent)
	if referer != "" {
		req.Header.Set("Referer", referer)
	}
	req.Header.Set("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8,application/signed-exchange;v=b3;q=0.7")
	req.Header.Set("Accept-Language", "en-US,en;q=0.9")
	req.Header.Set("Upgrade-Insecure-Requests", "1")
	req.Header.Set("Sec-Fetch-Dest", "document")
	req.Header.Set("Sec-Fetch-Mode", "navigate")
	req.Header.Set("Sec-Fetch-Site", "cross-site")
	req.Header.Set("Sec-Fetch-User", "?1")
}

func sessionGUID(sess *Session) string {
	if sess.ClientGUID != "" {
		return sess.ClientGUID
	}
	if sess.State != "" {
		return sess.State
	}
	return "web"
}

func (c *Client) FetchQRCodeImage(ctx context.Context, sess *Session) ([]byte, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, sess.QRCodeURL, nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("User-Agent", PCUserAgent)
	resp, err := sess.HTTPClient.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	data, err := io.ReadAll(resp.Body)
	if err != nil {
		return nil, err
	}
	if rejection := classifyHTTPRejection(resp.StatusCode, data); rejection != nil {
		return nil, noteUpstreamRejection(c.activeGuard(), resp.StatusCode, data)
	}
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return nil, fmt.Errorf("QR image HTTP %d", resp.StatusCode)
	}
	if err := validateQRCodeImage(data); err != nil {
		return nil, err
	}
	return data, nil
}

func (c *Client) PollQRCode(ctx context.Context, sess *Session) (PollResult, error) {
	sess.mu.Lock()
	defer sess.mu.Unlock()
	if sess.LoginBuffer != "" {
		return PollResult{Status: "confirmed"}, nil
	}
	if sess.AuthorizeCode != "" {
		code := 405
		return PollResult{Status: "authorized", ErrCode: &code, Code: sess.AuthorizeCode}, nil
	}
	if sess.Age() >= QRCodeValidity {
		sess.Status = "expired"
		return PollResult{Status: "expired"}, nil
	}
	u := longPollBase + "?" + url.Values{
		"uuid": {sess.WXUUID},
		"_":    {strconv.FormatInt(time.Now().UnixMilli(), 10)},
	}.Encode()
	reqCtx, cancel := context.WithTimeout(ctx, qrPollWait)
	defer cancel()
	req, err := http.NewRequestWithContext(reqCtx, http.MethodGet, u, nil)
	if err != nil {
		return PollResult{}, err
	}
	req.Header.Set("User-Agent", PCUserAgent)
	pollClient := *sess.HTTPClient
	if pollClient.Timeout == 0 || pollClient.Timeout < qrPollLimit {
		pollClient.Timeout = qrPollLimit
	}
	resp, err := pollClient.Do(req)
	if err != nil {
		return c.pollTransient(ctx, sess)
	}
	defer resp.Body.Close()
	body, readErr := io.ReadAll(resp.Body)
	if readErr != nil {
		return c.pollTransient(ctx, sess)
	}
	if rejection := classifyHTTPRejection(resp.StatusCode, body); rejection != nil {
		return PollResult{}, noteUpstreamRejection(c.activeGuard(), resp.StatusCode, body)
	}
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return c.pollTransient(ctx, sess)
	}
	text := string(body)
	errcode, code := parsePoll(text)
	switch {
	case errcode != nil && *errcode == 408:
		sess.Status = "pending"
		return PollResult{Status: "pending", ErrCode: errcode, Code: code}, nil
	case errcode != nil && *errcode == 404:
		sess.Status = "scanned"
		return PollResult{Status: "scanned", ErrCode: errcode, Code: code}, nil
	case errcode != nil && *errcode == 403:
		sess.Status = "cancelled"
		return PollResult{Status: "cancelled", ErrCode: errcode, Code: code}, nil
	case errcode != nil && *errcode == 402:
		sess.Status = "expired"
		return PollResult{Status: "expired", ErrCode: errcode, Code: code}, nil
	case errcode != nil && *errcode == 405 && code != "":
		sess.AuthorizeCode = code
		sess.Status = "authorized"
		return PollResult{Status: "authorized", ErrCode: errcode, Code: code}, nil
	case errcode == nil:
		// 空响应、被截断的页面或网关/代理 HTML：PC 前端同样忽略并继续轮询，
		// 这里按 transient pending 处理，等 2 分钟有效期到了再提示失效。
		return c.pollTransient(ctx, sess)
	default:
		sess.Status = "unknown"
		if len(text) > 200 {
			text = text[:200]
		}
		sess.Error = text
		return PollResult{Status: "unknown", ErrCode: errcode, Code: code, Message: text}, nil
	}
}

// pollTransient 把长轮询的读超时、连接被中断（software caused connection abort /
// EOF / reset）以及其他非拒绝类响应统一降级为 pending，并短暂退避。
// 上游取消（退出页面/换码/到期）仍返回 ctx.Err()，由调用方按取消处理。
func (c *Client) pollTransient(ctx context.Context, sess *Session) (PollResult, error) {
	if ctx.Err() != nil {
		return PollResult{}, ctx.Err()
	}
	if sess.Age() >= QRCodeValidity {
		sess.Status = "expired"
		return PollResult{Status: "expired"}, nil
	}
	sess.Status = "pending"
	timer := time.NewTimer(qrPollErrorBackoff)
	defer timer.Stop()
	select {
	case <-ctx.Done():
		return PollResult{}, ctx.Err()
	case <-timer.C:
	}
	if sess.Age() >= QRCodeValidity {
		sess.Status = "expired"
		return PollResult{Status: "expired"}, nil
	}
	return PollResult{Status: "pending"}, nil
}

func (c *Client) GetLoginBuffer(ctx context.Context, sess *Session) (protocol.LoginBufferResult, error) {
	sess.mu.Lock()
	defer sess.mu.Unlock()
	if sess.LoginBuffer != "" && sess.Credentials != nil {
		return protocol.LoginBufferResult{LoginBuffer: sess.LoginBuffer, Credentials: *sess.Credentials}, nil
	}
	if sess.AuthorizeCode == "" {
		return protocol.LoginBufferResult{}, fmt.Errorf("QR session is not authorized yet")
	}
	guid := sessionGUID(sess)
	if sess.ClientGUID == "" {
		base := c.defaultDevice()
		device, err := ResolveDevice(base.GUID, base.Qimei36)
		if err != nil {
			return protocol.LoginBufferResult{}, err
		}
		sess.ClientGUID, sess.Qimei36, sess.State = device.GUID, device.Qimei36, device.GUID
		guid = device.GUID
	}
	cb := callbackURL + "?" + url.Values{
		"login_type": {"WX"},
		"code":       {sess.AuthorizeCode},
		"state":      {guid},
	}.Encode()
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, cb, nil)
	if err != nil {
		return protocol.LoginBufferResult{}, err
	}
	applyBrowserHeaders(req, "https://open.weixin.qq.com/")
	deviceCookies := appstoreDeviceCookies(guid, sess.Qimei36)
	for _, ck := range deviceCookies {
		req.AddCookie(ck)
	}
	if cbURL, parseErr := url.Parse(cb); parseErr == nil {
		sess.Jar.SetCookies(cbURL, deviceCookies)
	}
	resp, err := sess.HTTPClient.Do(req)
	if err != nil {
		return protocol.LoginBufferResult{}, err
	}
	body, _ := io.ReadAll(resp.Body)
	_ = resp.Body.Close()
	if rejection := classifyHTTPRejection(resp.StatusCode, body); rejection != nil {
		return protocol.LoginBufferResult{}, noteUpstreamRejection(c.activeGuard(), resp.StatusCode, body)
	}
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return protocol.LoginBufferResult{}, fmt.Errorf("OAuth callback HTTP %d: %s", resp.StatusCode, snippet(body))
	}
	creds, err := credentialsFromJar(sess.Jar, cb)
	if err != nil {
		if looksLikeRejectionBody(body) {
			return protocol.LoginBufferResult{}, noteUpstreamRejection(c.activeGuard(), resp.StatusCode, body)
		}
		return protocol.LoginBufferResult{}, err
	}
	creds.GUID = guid
	lb, err := c.loginBuffers.FetchLoginBuffer(ctx, creds)
	if err != nil {
		var httpErr *protocol.HTTPStatusError
		if errors.As(err, &httpErr) && (isRejectionStatus(httpErr.StatusCode) || looksLikeRejectionBody([]byte(httpErr.Body))) {
			c.activeGuard().NoteRejection()
			return protocol.LoginBufferResult{}, &RejectionError{Status: httpErr.StatusCode, Body: httpErr.Body}
		}
		return protocol.LoginBufferResult{}, err
	}
	c.activeGuard().NoteSuccess()
	sess.Credentials = &creds
	sess.LoginBuffer = lb
	sess.Status = "confirmed"
	return protocol.LoginBufferResult{LoginBuffer: lb, Credentials: creds}, nil
}

func (c *Client) GetLoginBufferFromCode(ctx context.Context, code string) (protocol.LoginBufferResult, error) {
	code = strings.TrimSpace(code)
	if code == "" {
		return protocol.LoginBufferResult{}, fmt.Errorf("authorize code is empty")
	}
	jar, err := cookiejar.New(nil)
	if err != nil {
		return protocol.LoginBufferResult{}, err
	}
	base := c.defaultDevice()
	device, err := ResolveDevice(base.GUID, base.Qimei36)
	if err != nil {
		return protocol.LoginBufferResult{}, err
	}
	sess := &Session{
		Product:       ProductAppstore,
		ClientGUID:    device.GUID,
		Qimei36:       device.Qimei36,
		State:         device.GUID,
		HTTPClient:    &http.Client{Timeout: c.timeout, Jar: jar, Transport: c.transport},
		Jar:           jar,
		AuthorizeCode: code,
		Status:        "authorized",
		CreatedAt:     time.Now(),
	}
	return c.GetLoginBuffer(ctx, sess)
}

func (c *Client) RefreshLoginBuffer(ctx context.Context, creds protocol.LoginBufferCredentials) (protocol.LoginBufferResult, error) {
	return c.loginBuffers.RefreshLoginBuffer(ctx, creds)
}

func DataURIJPEG(data []byte) string {
	return DataURIImage(data)
}

func DataURIImage(data []byte) string {
	mime := http.DetectContentType(data)
	if !strings.HasPrefix(mime, "image/") {
		mime = "image/jpeg"
	}
	return "data:" + mime + ";base64," + base64.StdEncoding.EncodeToString(data)
}

func validateQRCodeImage(data []byte) error {
	if len(data) == 0 {
		return fmt.Errorf("微信二维码接口返回空内容，可能被网络或代理拦截")
	}
	if _, format, err := image.DecodeConfig(bytes.NewReader(data)); err != nil {
		return fmt.Errorf("微信二维码接口返回的不是有效图片，可能被网络或代理拦截（%s）", format)
	}
	return nil
}

func parsePoll(text string) (*int, string) {
	var out *int
	if m := errRE.FindStringSubmatch(text); len(m) == 2 {
		n, _ := strconv.Atoi(m[1])
		out = &n
	}
	code := ""
	if m := codeRE.FindStringSubmatch(text); len(m) == 2 {
		code = m[1]
	}
	return out, code
}

func credentialsFromJar(jar http.CookieJar, rawURL string) (protocol.LoginBufferCredentials, error) {
	u, _ := url.Parse(rawURL)
	var cookies []*http.Cookie
	if u != nil {
		cookies = append(cookies, jar.Cookies(u)...)
	}
	hostURL, _ := url.Parse("https://yybadaccess.3g.qq.com/")
	cookies = append(cookies, jar.Cookies(hostURL)...)
	values := map[string]string{}
	for _, ck := range cookies {
		values[ck.Name] = ck.Value
	}
	openid := values["openid"]
	accessToken := values["accesstoken"]
	if openid == "" || accessToken == "" {
		return protocol.LoginBufferCredentials{}, fmt.Errorf("OAuth callback did not set required cookies")
	}
	expiresIn := int64(7200)
	if values["expires_in"] != "" {
		if n, err := strconv.ParseInt(values["expires_in"], 10, 64); err == nil && n > 0 {
			expiresIn = n
		}
	}
	return protocol.LoginBufferCredentials{
		OpenID:       openid,
		AccessToken:  accessToken,
		RefreshToken: values["refreshtoken"],
		LoginType:    defaultString(values["logintype"], "WX"),
		Nickname:     values["nickname"],
		ExpiresAt:    time.Now().Unix() + expiresIn,
		ExpiresIn:    expiresIn,
	}, nil
}

func defaultString(s, def string) string {
	if s == "" {
		return def
	}
	return s
}

func randomHex(n int) (string, error) {
	b := make([]byte, n)
	if _, err := rand.Read(b); err != nil {
		return "", err
	}
	return hex.EncodeToString(b), nil
}

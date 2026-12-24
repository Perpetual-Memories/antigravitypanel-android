package qr

import (
	"errors"
	"fmt"
	"strings"
	"sync"
	"time"
)

// 对齐 PC 2.0.3 的退避/预算默认值（见 微信扫码登录改进_2.0.3.md §4.9）。
// 目的：频繁取码/频繁登录会被微信风控返回 403，本地先拦住而不是等上游拉黑。
const (
	EffectiveRecoveryCooldown = 300 * time.Second
	EffectiveFreshWindow      = 120 * time.Second
	DefaultLoginBudgetWindow  = 600 * time.Second
	DefaultLoginBudgetLimit   = 8
	DefaultCircuitThreshold   = 3
	DefaultCircuitOpen        = 1800 * time.Second
)

// GuardConfig 零值字段使用上面的默认值。Now 仅测试注入。
type GuardConfig struct {
	RecoveryCooldown time.Duration
	FreshWindow      time.Duration
	BudgetWindow     time.Duration
	BudgetLimit      int
	CircuitThreshold int
	CircuitOpen      time.Duration
	Now              func() time.Time
}

func (c GuardConfig) withDefaults() GuardConfig {
	if c.RecoveryCooldown <= 0 {
		c.RecoveryCooldown = EffectiveRecoveryCooldown
	}
	if c.FreshWindow <= 0 {
		c.FreshWindow = EffectiveFreshWindow
	}
	if c.BudgetWindow <= 0 {
		c.BudgetWindow = DefaultLoginBudgetWindow
	}
	if c.BudgetLimit <= 0 {
		c.BudgetLimit = DefaultLoginBudgetLimit
	}
	if c.CircuitThreshold <= 0 {
		c.CircuitThreshold = DefaultCircuitThreshold
	}
	if c.CircuitOpen <= 0 {
		c.CircuitOpen = DefaultCircuitOpen
	}
	if c.Now == nil {
		c.Now = time.Now
	}
	return c
}

// DefaultGuardConfig 返回默认配置（测试可直接构造自己的 Guard）。
func DefaultGuardConfig() GuardConfig { return GuardConfig{}.withDefaults() }

// RateLimitError 表示本地预算/退避拦下了这次取码，RetryAfter 是建议等待时长。
// Kind 取值：circuit_open（熔断）、cooldown（风控退避）、login_budget（窗口预算）。
type RateLimitError struct {
	Kind       string
	RetryAfter time.Duration
}

func (e *RateLimitError) Error() string {
	wait := formatWaitCeil(e.RetryAfter)
	switch e.Kind {
	case "circuit_open":
		return fmt.Sprintf("连续多次被微信风控拒绝，已暂停扫码登录，请 %s 后再试", wait)
	case "login_budget":
		return fmt.Sprintf("短时间获取登录二维码过多，请 %s 后再试，避免频繁登录触发风控", wait)
	default:
		return fmt.Sprintf("操作过于频繁，已被微信风控暂时限制，请 %s 后再试", wait)
	}
}

func formatWaitCeil(d time.Duration) string {
	if d <= 0 {
		return "1 秒"
	}
	secs := int64((d + time.Second - 1) / time.Second)
	if secs < 60 {
		return fmt.Sprintf("%d 秒", secs)
	}
	minutes := secs / 60
	rest := secs % 60
	if rest == 0 {
		return fmt.Sprintf("%d 分钟", minutes)
	}
	return fmt.Sprintf("%d 分 %d 秒", minutes, rest)
}

var (
	// ErrCircuitOpen 仅作 errors.Is 判断用；具体等待时长看 *RateLimitError。
	ErrCircuitOpen = errors.New("二维码登录熔断中")
)

// Guard 在进程内共享（每个 Go 客户端实例都写入同一个 defaultGuard），
// 所以 Kotlin 每次点「重新获取二维码」新建引擎也不会绕过退避。
type Guard struct {
	mu       sync.Mutex
	cfg      GuardConfig
	attempts []time.Time
	cooldown time.Time
	circuit  time.Time
	// 连续被上游拒绝的次数；一次成功会清零。
	rejections  int
	lastSuccess time.Time
}

func NewGuard(cfg GuardConfig) *Guard {
	return &Guard{cfg: cfg.withDefaults()}
}

var defaultGuard = NewGuard(DefaultGuardConfig())

// AllowQR 在真正发取码请求之前调用：熔断/退避期内直接拒绝；否则记一次窗口预算。
func (g *Guard) AllowQR() error {
	g.mu.Lock()
	defer g.mu.Unlock()
	now := g.cfg.Now()
	if now.Before(g.circuit) {
		return &RateLimitError{Kind: "circuit_open", RetryAfter: g.circuit.Sub(now)}
	}
	if now.Before(g.cooldown) {
		return &RateLimitError{Kind: "cooldown", RetryAfter: g.cooldown.Sub(now)}
	}
	cutoff := now.Add(-g.cfg.BudgetWindow)
	kept := g.attempts[:0]
	for _, at := range g.attempts {
		if at.After(cutoff) {
			kept = append(kept, at)
		}
	}
	g.attempts = kept
	if len(g.attempts) >= g.cfg.BudgetLimit {
		wait := g.attempts[0].Add(g.cfg.BudgetWindow).Sub(now)
		return &RateLimitError{Kind: "login_budget", RetryAfter: wait}
	}
	g.attempts = append(g.attempts, now)
	return nil
}

// NoteRejection 记录一次被微信/应用宝明确拒绝（HTTP 403/429 或风控文案）。
// 单次拒绝进入 300s 冷却；连续拒绝达到阈值再熔断 1800s。
func (g *Guard) NoteRejection() {
	g.mu.Lock()
	defer g.mu.Unlock()
	now := g.cfg.Now()
	g.rejections++
	g.cooldown = now.Add(g.cfg.RecoveryCooldown)
	if g.rejections >= g.cfg.CircuitThreshold {
		g.circuit = now.Add(g.cfg.CircuitOpen)
	}
}

// NoteSuccess 在拿到 login_buffer 后调用：清零连续拒绝计数。
func (g *Guard) NoteSuccess() {
	g.mu.Lock()
	defer g.mu.Unlock()
	g.rejections = 0
	g.lastSuccess = g.cfg.Now()
}

// RejectionError 表示上游明确拒绝（区别于普通网络错误）。
type RejectionError struct {
	Status int
	Body   string
}

func (e *RejectionError) Error() string {
	if e.Body == "" {
		return fmt.Sprintf("微信登录被拒绝（HTTP %d）", e.Status)
	}
	return fmt.Sprintf("微信登录被拒绝（HTTP %d）：%s", e.Status, e.Body)
}

var rejectionKeywords = []string{
	"访问过于频繁", "操作频繁", "操作过于频繁", "频率", "风控",
	"too frequent", "frequent", "forbidden", "risk control",
}

// isRejectionStatus 判断 HTTP 层是否属于明确的拒绝/风控。
func isRejectionStatus(status int) bool {
	return status == 403 || status == 429
}

// looksLikeRejectionBody 检查响应体里是否包含风控/频繁提示（大小写不敏感）。
func looksLikeRejectionBody(body []byte) bool {
	text := strings.ToLower(string(body))
	for _, kw := range rejectionKeywords {
		if strings.Contains(text, kw) {
			return true
		}
	}
	return false
}

func classifyHTTPRejection(status int, body []byte) error {
	if isRejectionStatus(status) || looksLikeRejectionBody(body) {
		return &RejectionError{Status: status, Body: snippet(body)}
	}
	return nil
}

func snippet(body []byte) string {
	text := strings.TrimSpace(string(body))
	if len(text) > 160 {
		text = text[:160]
	}
	return strings.ReplaceAll(text, "\n", " ")
}

// noteUpstreamRejection 把明确的拒绝反馈到 Guard，并返回包装错误。
func noteUpstreamRejection(g *Guard, status int, body []byte) error {
	g.NoteRejection()
	return &RejectionError{Status: status, Body: snippet(body)}
}

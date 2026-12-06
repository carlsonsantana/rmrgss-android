/*
 * M3 dependency smoke test: calls into every cross-compiled library on the device and
 * exercises the parts mkxp-z relies on. Each check logs "M3 check <name>: OK|FAIL ...".
 * Replaced by mkxp-z at M4.
 */
#include "deps_check.h"

#include <string.h>

#include "SDL.h"
#include "SDL_image.h"
#include "SDL_ttf.h"
#include "SDL_sound.h"

#include <ogg/ogg.h>
#include <vorbis/codec.h>
#include <theora/theoradec.h>
#include <pixman.h>
#include <physfs.h>
#include <iconv.h>
#include <uchardet.h>
#include <openssl/crypto.h>
#include <AL/al.h>
#include <AL/alc.h>
#include <ruby.h>

static int g_pass, g_fail;

static void report(const char *name, int ok, const char *detail)
{
    if (ok) g_pass++; else g_fail++;
    SDL_Log("M3 check %-10s: %s  %s", name, ok ? "OK  " : "FAIL", detail ? detail : "");
}

/* A valid 1x1 red PNG: proves SDL2_image's PNG decoder (stb_image) works. */
static const unsigned char k_png[] = {
    0x89,0x50,0x4E,0x47,0x0D,0x0A,0x1A,0x0A,0x00,0x00,0x00,0x0D,0x49,0x48,0x44,0x52,
    0x00,0x00,0x00,0x01,0x00,0x00,0x00,0x01,0x08,0x02,0x00,0x00,0x00,0x90,0x77,0x53,
    0xDE,0x00,0x00,0x00,0x0C,0x49,0x44,0x41,0x54,0x08,0xD7,0x63,0xF8,0xCF,0xC0,0x00,
    0x00,0x03,0x01,0x01,0x00,0x18,0xDD,0x8D,0xB0,0x00,0x00,0x00,0x00,0x49,0x45,0x4E,
    0x44,0xAE,0x42,0x60,0x82
};

static void check_sdl_image(void)
{
    char buf[128];
    const SDL_version *v = IMG_Linked_Version();
    int flags = IMG_Init(IMG_INIT_PNG | IMG_INIT_JPG);
    SDL_Surface *s = IMG_Load_RW(SDL_RWFromConstMem(k_png, sizeof k_png), 1);
    SDL_snprintf(buf, sizeof buf, "v%d.%d.%d init=0x%x png=%dx%d%s%s", v->major, v->minor,
                 v->patch, flags, s ? s->w : 0, s ? s->h : 0, s ? "" : " err=",
                 s ? "" : IMG_GetError());
    report("SDL_image", s && s->w == 1 && s->h == 1, buf);
    if (s) SDL_FreeSurface(s);
}

static void check_sdl_ttf(void)
{
    char buf[96];
    const SDL_version *v = TTF_Linked_Version();
    int ok = TTF_Init() == 0;
    int fmaj = 0, fmin = 0, fpat = 0, hmaj = 0, hmin = 0, hpat = 0;
    TTF_GetFreeTypeVersion(&fmaj, &fmin, &fpat);
    TTF_GetHarfBuzzVersion(&hmaj, &hmin, &hpat);
    SDL_snprintf(buf, sizeof buf, "v%d.%d.%d freetype %d.%d.%d harfbuzz %d.%d.%d", v->major,
                 v->minor, v->patch, fmaj, fmin, fpat, hmaj, hmin, hpat);
    report("SDL_ttf", ok && fmaj >= 2 && hmaj > 0, buf);
}

static void check_sdl_sound(void)
{
    char buf[256];
    Sound_Version v;
    Sound_GetLinkedVersion(&v);
    int ok = Sound_Init() != 0;
    int n = 0, pos;
    pos = SDL_snprintf(buf, sizeof buf, "v%d.%d.%d decoders:", v.major, v.minor, v.patch);
    for (const Sound_DecoderInfo **d = Sound_AvailableDecoders(); d && *d; d++, n++)
        if (pos < (int)sizeof buf - 8)
            pos += SDL_snprintf(buf + pos, sizeof buf - pos, " %s", (*d)->extensions[0]);
    report("SDL_sound", ok && n > 0, buf);
}

static void check_xiph(void)
{
    char buf[128];
    ogg_sync_state oy;
    int ogg_ok = ogg_sync_init(&oy) == 0;
    ogg_sync_clear(&oy);
    SDL_snprintf(buf, sizeof buf, "ogg_sync_init=%s", ogg_ok ? "ok" : "fail");
    report("ogg", ogg_ok, buf);
    report("vorbis", strstr(vorbis_version_string(), "libVorbis") != NULL, vorbis_version_string());
    report("theora", strstr(th_version_string(), "Xiph") != NULL, th_version_string());
}

static void check_pixman(void)
{
    /* Composite one solid pixel to prove pixman code runs, not just links. */
    uint32_t dst = 0;
    pixman_image_t *d = pixman_image_create_bits(PIXMAN_a8r8g8b8, 1, 1, &dst, 4);
    pixman_color_t c = { 0xffff, 0x0000, 0x0000, 0xffff };
    pixman_image_t *src = pixman_image_create_solid_fill(&c);
    pixman_image_composite32(PIXMAN_OP_SRC, src, NULL, d, 0, 0, 0, 0, 0, 0, 1, 1);
    pixman_image_unref(src);
    pixman_image_unref(d);
    char buf[64];
    SDL_snprintf(buf, sizeof buf, "%s pixel=0x%08x", pixman_version_string(), dst);
    report("pixman", dst == 0xffff0000u, buf);
}

/* PhysFS must be PHYSFS_init()ed before any other call (it crashes otherwise).
 * On Android, argv0 = NULL is fine (base dir falls back to "/"). Write a file into the
 * app's internal storage (filesDir, where saves will go, ADR 0008) and read it back. */
static void check_physfs(void)
{
    char buf[256];
    PHYSFS_Version v;
    PHYSFS_getLinkedVersion(&v);
    if (!PHYSFS_init(NULL)) {
        SDL_snprintf(buf, sizeof buf, "init failed: %s",
                     PHYSFS_getErrorByCode(PHYSFS_getLastErrorCode()));
        report("physfs", 0, buf);
        return;
    }
    int n = 0;
    for (const PHYSFS_ArchiveInfo **i = PHYSFS_supportedArchiveTypes(); i && *i; i++) n++;

    const char *dir = SDL_AndroidGetInternalStoragePath();
    const char msg[] = "physfs-roundtrip";
    char back[sizeof msg] = {0};
    int ok = dir && PHYSFS_setWriteDir(dir);
    PHYSFS_File *f = ok ? PHYSFS_openWrite("m3_physfs.txt") : NULL;
    ok = f && PHYSFS_writeBytes(f, msg, sizeof msg) == (PHYSFS_sint64)sizeof msg;
    if (f) PHYSFS_close(f);
    ok = ok && PHYSFS_mount(dir, "/save", 0);
    f = ok ? PHYSFS_openRead("/save/m3_physfs.txt") : NULL;
    ok = f && PHYSFS_readBytes(f, back, sizeof back) == (PHYSFS_sint64)sizeof back
            && memcmp(back, msg, sizeof msg) == 0;
    if (f) PHYSFS_close(f);
    if (ok) PHYSFS_delete("m3_physfs.txt");

    SDL_snprintf(buf, sizeof buf, "v%d.%d.%d archive types=%d write+read %s: %s%s", v.major,
                 v.minor, v.patch, n, dir ? dir : "(no dir)", ok ? "ok" : "FAILED ",
                 ok ? "" : PHYSFS_getErrorByCode(PHYSFS_getLastErrorCode()));
    report("physfs", v.major == 3 && n > 0 && ok, buf);
    PHYSFS_deinit();
}

static void check_iconv_uchardet(void)
{
    /* "日本" in Shift_JIS -> UTF-8: RPG Maker games from Japan use Shift_JIS text. */
    char sjis[] = "\x93\xfa\x96\x7b";
    char out[16] = {0};
    char *in = sjis, *o = out;
    size_t inl = 4, outl = sizeof out - 1;
    iconv_t cd = iconv_open("UTF-8", "SHIFT_JIS");
    int ok = cd != (iconv_t)-1 && iconv(cd, &in, &inl, &o, &outl) != (size_t)-1;
    if (cd != (iconv_t)-1) iconv_close(cd);
    char buf[96];
    SDL_snprintf(buf, sizeof buf, "SJIS->UTF8 \"%s\"", out);
    report("iconv", ok && strcmp(out, "\xe6\x97\xa5\xe6\x9c\xac") == 0, buf);

    uchardet_t ud = uchardet_new();
    const char *txt = "\x82\xb1\x82\xf1\x82\xc9\x82\xbf\x82\xcd\x81\x41\x90\xa2\x8a\x45"
                      "\x81\x42\x82\xb1\x82\xea\x82\xcd\x83\x65\x83\x58\x83\x67\x82\xc5\x82\xb7\x81\x42";
    uchardet_handle_data(ud, txt, strlen(txt));
    uchardet_data_end(ud);
    const char *cs = uchardet_get_charset(ud);
    SDL_snprintf(buf, sizeof buf, "detected \"%s\"", cs);
    report("uchardet", cs && SDL_strcasecmp(cs, "SHIFT_JIS") == 0, buf);
    uchardet_delete(ud);
}

static void check_openssl(void)
{
    report("openssl", OpenSSL_version_num() >= 0x30000000L, OpenSSL_version(OPENSSL_VERSION));
}

static void check_openal(void)
{
    char buf[160];
    ALCdevice *dev = alcOpenDevice(NULL);
    ALCcontext *ctx = dev ? alcCreateContext(dev, NULL) : NULL;
    if (ctx) alcMakeContextCurrent(ctx);
    SDL_snprintf(buf, sizeof buf, "device=\"%s\" AL_VERSION=\"%s\"",
                 dev ? alcGetString(dev, ALC_DEVICE_SPECIFIER) : "(none)",
                 ctx ? (const char *)alGetString(AL_VERSION) : "(no context)");
    report("openal", ctx != NULL, buf);
    if (ctx) { alcMakeContextCurrent(NULL); alcDestroyContext(ctx); }
    if (dev) alcCloseDevice(dev);
}

/* Ruby: boot the VM like mkxp-z does, then use what RPG Maker XP needs:
 * Zlib (Scripts.rxdata is zlib-compressed), Marshal (all .rxdata files), Shift_JIS. */
static VALUE ruby_body(VALUE unused)
{
    (void)unused;
    return rb_eval_string(
        "require 'zlib'\n"
        "z = Zlib::Inflate.inflate(Zlib::Deflate.deflate('RGSS' * 64))\n"
        "m = Marshal.load(Marshal.dump({hp: [1, 2.5, 'x'], name: :hero}))\n"
        "s = \"\\u65e5\\u672c\".encode('Shift_JIS')\n"
        "require 'openssl'\n"
        /* C-level API: OpenSSL::Digest::SHA256 lives in openssl/digest.rb (pure-Ruby
           stdlib), which isn't shipped; only the statically linked C exts are. */
        "d = OpenSSL::Digest.new('SHA256').hexdigest('abc')[0, 8]\n"
        "ok = z.size == 256 && m[:name] == :hero && s.bytesize == 4 && d == 'ba7816bf'\n"
        "\"#{ok ? 'PASS' : 'FAIL'} #{RUBY_DESCRIPTION} zlib=#{Zlib::ZLIB_VERSION} "
        "sjis=#{s.bytes.map { |b| '%02x' % b }.join} sha256=#{d}\"");
}

static void check_ruby(void)
{
    int argc = 3;
    char *args[] = { "ruby", "-e", "", NULL };
    char **argv = args;
    ruby_sysinit(&argc, &argv);
    {
        RUBY_INIT_STACK;
        ruby_init();
        /* ruby_options() runs Init_ext/Init_enc: registers the static exts + encodings. */
        ruby_options(argc, argv);
        int state = 0;
        VALUE r = rb_protect(ruby_body, Qnil, &state);
        if (state) {
            VALUE err = rb_errinfo();
            VALUE msg = rb_funcall(err, rb_intern("full_message"), 0);
            report("ruby", 0, StringValueCStr(msg));
            rb_set_errinfo(Qnil);
        } else {
            const char *s = StringValueCStr(r);
            report("ruby", strncmp(s, "PASS", 4) == 0, s);
        }
    }
}

int deps_check_run(void)
{
    g_pass = g_fail = 0;
    SDL_version v;
    SDL_GetVersion(&v);
    char buf[32];
    SDL_snprintf(buf, sizeof buf, "v%d.%d.%d", v.major, v.minor, v.patch);
    report("SDL2", v.major == 2, buf);
    check_sdl_image();
    check_sdl_ttf();
    check_sdl_sound();
    check_xiph();
    check_pixman();
    check_physfs();
    check_iconv_uchardet();
    check_openssl();
    check_openal();
    check_ruby();
    SDL_Log("M3 checks: %d passed, %d failed", g_pass, g_fail);
    return g_fail == 0;
}

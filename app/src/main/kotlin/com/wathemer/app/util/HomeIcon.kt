// The home screen icon's rules: the choices, WhatsApp's two icon layers, the root scripts that lay overlays on them, and how their answers read.
// Nothing Android in it, so the desktop harness checks the same text the phone runs.
package com.wathemer.app.util

object HomeIcon {

    // ── Choices ──

    /** WhatsApp's own icon, stored as no key. */
    const val OWN = ""
    const val COLOUR = "colour"
    const val PICTURE = "picture"

    /** In the order the page shows them. */
    val CHOICES: List<String> = listOf(OWN, COLOUR, PICTURE)

    /** A stored value that is no choice reads as WhatsApp's own, never as the nearest one. */
    fun choice(stored: String?): String = stored?.takeIf { it in CHOICES } ?: OWN

    /** The names the page and the Icons row give the choices. */
    fun label(choice: String): String = when (choice(choice)) {
        COLOUR -> "Colour"
        PICTURE -> "Your picture"
        else -> "WhatsApp's own"
    }

    /** False greys Your picture everywhere, for a phone whose home screen cannot show one. */
    const val PICTURE_ALLOWED = true

    /** The first Android whose overlays take a picture file. */
    const val PICTURE_MIN_SDK = 34

    /** Whether Your picture can be laid on a phone running [sdk]; the page greys it and Apply sets it aside by this one rule. */
    fun pictureAllowed(sdk: Int, enabled: Boolean = PICTURE_ALLOWED): Boolean = enabled && sdk >= PICTURE_MIN_SDK

    /** The choice in force: a stored picture this phone may not take reads as WhatsApp's own. */
    fun choice(stored: String?, pictureAllowed: Boolean): String = choice(stored).let { if (it == PICTURE && !pictureAllowed) OWN else it }

    /** A blue, a dark and a pink, as MBWA offered; the first is the colour before one is picked. */
    val PRESETS: List<Int> = listOf(0xFF1E88E5.toInt(), 0xFF1F2C34.toInt(), 0xFFE91E63.toInt())
    val PRESET_NAMES: List<String> = listOf("Blue", "Dark", "Pink")

    /** WhatsApp's own background, for a preview that cannot read WhatsApp's icon. */
    const val WHATSAPP_GREEN = 0xFF25D366.toInt()

    // ── The picture layer ──

    /** The side of the picture laid on the background layer, the size WhatsApp's own layers have at the largest density. */
    const val LAYER = 432

    /** A launcher shows the middle two thirds of a layer, so the chosen square goes there and its edges stretch into the rest. */
    const val VISIBLE = LAYER * 2 / 3
    const val INSET = (LAYER - VISIBLE) / 2

    /** The crop is asked for at twice the visible size, so the scale down to it stays one smooth step. */
    const val CROP = VISIBLE * 2

    // ── WhatsApp's icon ──

    /** One app's icon: its package, the two layers its adaptive icon is made of, and the overlay names WaThemer gives them. */
    class Host(val pkg: String, val name: String, val background: String, val foreground: String, val backgroundOverlay: String, val foregroundOverlay: String)

    /** Both apps get the same choice; Business names its layers apart. */
    val HOSTS: List<Host> = listOf(
        Host(HostPackages.CONSUMER, "WhatsApp", "mipmap/ic_wa_background", "mipmap/ic_wa_foreground", "WaThemerHomeBg", "WaThemerHomeFg"),
        Host(HostPackages.BUSINESS, "WhatsApp Business", "mipmap/ic_wa_business_background", "mipmap/ic_wa_business_foreground", "WaThemerHomeBgW4b", "WaThemerHomeFgW4b"),
    )

    /** Android makes every overlay from the shell its own; WaThemer's all start with this, so one sweep finds them, the test ones included. */
    const val OWNER = "com.android.shell"
    const val PREFIX = "WaThemer"

    /** What WaThemer lays on one layer. */
    sealed interface Layer

    /** One colour over the whole layer. */
    data class Fill(val argb: Int) : Layer

    /** The chosen picture, from the module's folder. */
    data object Picture : Layer

    /** What a choice lays on the background and the foreground; null leaves WhatsApp's own layer. */
    class Plan(val background: Layer?, val foreground: Layer?) {
        val clears: Boolean get() = background == null && foreground == null
    }

    /** WhatsApp's own: nothing on either layer. */
    val CLEAR = Plan(null, null)

    /** The logo switch matters only for a picture: a colour always keeps WhatsApp's logo on it. */
    fun plan(choice: String, colour: Int, logo: Boolean): Plan = when (choice(choice)) {
        COLOUR -> Plan(Fill(colour), null)
        PICTURE -> Plan(Picture, if (logo) null else Fill(0))
        else -> CLEAR
    }

    /** What the last Apply laid, as one string, so the page can tell what is live from what is picked. */
    fun descriptor(choice: String, colour: Int, logo: Boolean, pictureStamp: Long): String = when (choice(choice)) {
        COLOUR -> "$COLOUR:${hex(colour)}"
        PICTURE -> "$PICTURE:${if (logo) "logo" else "nologo"}:$pictureStamp"
        else -> ""
    }

    /** The choice a stored descriptor names. */
    fun appliedChoice(descriptor: String): String = choice(descriptor.substringBefore(':'))

    /** Eight hex digits with the 0x `cmd overlay fabricate` reads. */
    fun hex(argb: Int): String = "0x" + Integer.toHexString(argb).padStart(8, '0')

    /** The type and value `cmd overlay fabricate` takes: a colour by its type number, which every Android with the command reads, or a file. */
    fun fabricateArgs(layer: Layer, moduleDir: String = MODULE_DIR): List<String> = when (layer) {
        is Fill -> listOf("0x1c", hex(layer.argb))
        Picture -> listOf("drawable", "$moduleDir/$PICTURE_FILE")
    }

    /** True when [printed], the first line `cmd overlay lookup` printed, shows [layer] in force; a colour prints as TypedValue writes it. */
    fun took(layer: Layer, printed: String): Boolean = when (layer) {
        is Fill -> printed.trim() == "#" + Integer.toHexString(layer.argb)
        Picture -> printed.trim().startsWith("frro:")
    }

    // ── The module ──

    const val MODULE_ID = "wathemer_home_icon"
    const val MODULE_DIR = "/data/adb/modules/$MODULE_ID"
    const val PICTURE_FILE = "bg.png"
    const val APPLY_FILE = "apply.sh"
    const val SERVICE_FILE = "service.sh"
    const val PROP_FILE = "module.prop"
    const val BOOT_LOG = "boot.log"

    /** The class app_process runs for Refresh home screen. */
    const val REFRESH_CLASS = "com.wathemer.app.util.HomeIconRefresh"

    /** What the root manager lists. */
    fun moduleProp(): String = listOf(
        "id=$MODULE_ID",
        "name=WaThemer home screen icon",
        "version=1",
        "versionCode=1",
        "author=WaThemer",
        "description=Lays WaThemer's WhatsApp home screen icon again after each restart, and removes itself once WaThemer is uninstalled.",
    ).joinToString("\n", postfix = "\n")

    /** Run by the root manager at each boot: a restart wipes the overlays, so they are laid again once WhatsApp's package is known. */
    fun serviceScript(appPackage: String, moduleDir: String = MODULE_DIR): String {
        val dir = sq(moduleDir)
        return listOf(
            "#!/system/bin/sh",
            "# Made by WaThemer. A restart wipes the overlays the home screen icon is made of, so this lays them again.",
            "until [ \"\$(getprop sys.boot_completed)\" = \"1\" ]; do sleep 2; done",
            "wt_n=0",
            "until pm path android >/dev/null 2>&1; do",
            "  wt_n=\$((wt_n + 1))",
            "  [ \"\$wt_n\" -ge 90 ] && exit 0",
            "  sleep 2",
            "done",
            "if ! pm path ${sq(appPackage)} >/dev/null 2>&1; then",
            "  rm -rf $dir",
            "  exit 0",
            "fi",
            "sh ${sq("$moduleDir/$APPLY_FILE")} > ${sq("$moduleDir/$BOOT_LOG")} 2>&1",
        ).joinToString("\n", postfix = "\n")
    }

    /** The shell helpers every script shares: the users, the users that have an app, and the sweep that turns WaThemer's overlays off but for any it is told to keep. */
    private val HELPERS: List<String> = listOf(
        "wt_users() {",
        "  pm list users 2>/dev/null | sed -n 's/.*UserInfo{\\([0-9][0-9]*\\):.*/\\1/p'",
        "}",
        "wt_has() {",
        "  for wt_u in \$(wt_users); do",
        "    pm path --user \"\$wt_u\" \"\$1\" >/dev/null 2>&1 && echo \"\$wt_u\"",
        "  done",
        "}",
        "wt_on() {",
        "  for wt_u in \$2; do",
        "    cmd overlay list --user \"\$wt_u\" \"\$1\" 2>/dev/null | sed -n 's/^\\[x\\] com\\.android\\.shell:\\($PREFIX[A-Za-z0-9_.]*\\)\$/\\1/p'",
        "  done",
        "}",
        "wt_off() {",
        "  for wt_u in \$2; do",
        "    for wt_v in \$(cmd overlay list --user \"\$wt_u\" \"\$1\" 2>/dev/null | sed -n 's/^\\[x\\] com\\.android\\.shell:\\($PREFIX[A-Za-z0-9_.]*\\)\$/\\1/p'); do",
        "      case \" \$3 \" in *\" \$wt_v \"*) ;; *) cmd overlay disable --user \"\$wt_u\" \"$OWNER:\$wt_v\" >/dev/null 2>&1 ;; esac",
        "    done",
        "  done",
        "}",
    )

    /** The helpers that make an overlay and read it back; a failed step prints why and stops the app it is for. */
    private val SETTERS: List<String> = listOf(
        // A command that throws prints a blank line and "Exception occurred" before the exception, so the first other line is why.
        "wt_why() {",
        "  echo \"\$1\" | grep -v -e '^[[:space:]]*\$' -e '^Exception occurred' | head -n 1",
        "}",
        "wt_set() {",
        "  wt_o=\$(cmd overlay fabricate --target \"\$1\" --name \"\$2\" \"\$1:\$3\" \"\$4\" \"\$5\" 2>&1) || { echo \"WT fail \$1 \$(wt_why \"\$wt_o\")\"; return 1; }",
        "  for wt_u in \$6; do",
        // Enabling also moves an overlay above its siblings, which reorders a live pair and reloads WhatsApp, so one already on is left alone.
        "    cmd overlay list --user \"\$wt_u\" \"\$1\" 2>/dev/null | grep -qxF \"[x] $OWNER:\$2\" && continue",
        "    wt_o=\$(cmd overlay enable --user \"\$wt_u\" \"$OWNER:\$2\" 2>&1) || { echo \"WT fail \$1 \$(wt_why \"\$wt_o\")\"; return 1; }",
        "  done",
        "}",
        "wt_look() {",
        "  wt_f=\$(echo \$3 | cut -d ' ' -f 1)",
        "  echo \"WT look \$1 \$2 \$(cmd overlay lookup --user \"\$wt_f\" \"\$1\" \"\$1:\$4\" 2>&1 | head -n 1)\"",
        "}",
    )

    /** The module's own script: lays the plan on every user that has each app, run once by Apply and again at each boot. */
    fun applyScript(plan: Plan, moduleDir: String = MODULE_DIR): String {
        require(!plan.clears) { "WhatsApp's own needs no module" }
        val out = ArrayList<String>()
        out += "#!/system/bin/sh"
        out += "# Made by WaThemer. Lays its home screen icon over WhatsApp's own; Apply runs it, and service.sh after each restart."
        out += HELPERS
        out += SETTERS
        out += "echo \"WT root \$(id -u)\""
        for (host in HOSTS) {
            val p = sq(host.pkg)
            out += "wt_us=\$(wt_has $p)"
            out += "if [ -z \"\$wt_us\" ]; then"
            out += "  echo \"WT skip ${host.pkg}\""
            out += "else"
            // Remaking a live overlay keeps it on and swaps its file, so only what this plan does not remake goes off first.
            val keep = listOfNotNull(plan.background?.let { host.backgroundOverlay }, plan.foreground?.let { host.foregroundOverlay })
            out += "  wt_off $p \"\$wt_us\" ${sq(keep.joinToString(" "))}"
            val sets = ArrayList<String>()
            val looks = ArrayList<String>()
            plan.background?.let {
                sets += setCall(host.pkg, host.backgroundOverlay, host.background, it, moduleDir)
                looks += "    wt_look $p bg \"\$wt_us\" ${sq(host.background)}"
            }
            plan.foreground?.let {
                sets += setCall(host.pkg, host.foregroundOverlay, host.foreground, it, moduleDir)
                looks += "    wt_look $p fg \"\$wt_us\" ${sq(host.foreground)}"
            }
            out += "  if " + sets.joinToString(" && ") + "; then"
            out += looks
            out += "    echo \"WT done ${host.pkg}\""
            out += "  else"
            out += "    wt_off $p \"\$wt_us\""
            out += "  fi"
            out += "fi"
        }
        return out.joinToString("\n", postfix = "\n")
    }

    private fun setCall(pkg: String, overlay: String, resource: String, layer: Layer, moduleDir: String): String {
        val (type, value) = fabricateArgs(layer, moduleDir)
        return "wt_set ${sq(pkg)} ${sq(overlay)} ${sq(resource)} ${sq(type)} ${sq(value)} \"\$wt_us\""
    }

    /** What Apply runs as root for a colour or a picture: the staged folder becomes the module, the picture gets a label Android can read, then the module's script runs. */
    fun installScript(stageDir: String, moduleDir: String = MODULE_DIR): String {
        val m = sq(moduleDir)
        val pic = sq("$moduleDir/$PICTURE_FILE")
        return listOf(
            "echo \"WT root \$(id -u)\"",
            "if [ ! -f ${sq("$stageDir/$APPLY_FILE")} ]; then echo \"WT fail module nothing staged\"; exit 0; fi",
            "rm -rf $m",
            "if mkdir -p $m && cp ${sq(stageDir)}/* $m/; then",
            "  chmod 0755 $m",
            "  chmod 0644 $m/*",
            "  chmod 0755 ${sq("$moduleDir/$APPLY_FILE")} ${sq("$moduleDir/$SERVICE_FILE")}",
            "  if [ -f $pic ]; then",
            // KernelSU's label first, then Magisk's: the shell hands the picture over only if the system server may read it.
            "    chcon u:object_r:ksu_file:s0 $pic 2>/dev/null || chcon u:object_r:magisk_file:s0 $pic 2>/dev/null",
            "    echo \"WT label \$(ls -Z $pic 2>&1 | head -n 1)\"",
            "  fi",
            "  echo \"WT module written\"",
            "  sh ${sq("$moduleDir/$APPLY_FILE")}",
            "else",
            "  rm -rf $m",
            "  echo \"WT fail module could not be written\"",
            "fi",
        ).joinToString("\n", postfix = "\n")
    }

    /** What Apply runs as root for WhatsApp's own: every WaThemer overlay off on both apps, then the module goes. */
    fun clearScript(moduleDir: String = MODULE_DIR): String {
        val out = ArrayList<String>()
        out += "echo \"WT root \$(id -u)\""
        out += HELPERS
        for (host in HOSTS) {
            val p = sq(host.pkg)
            out += "wt_us=\$(wt_has $p)"
            out += "if [ -z \"\$wt_us\" ]; then"
            out += "  echo \"WT skip ${host.pkg}\""
            out += "else"
            out += "  wt_off $p \"\$wt_us\""
            out += "  wt_left=\$(wt_on $p \"\$wt_us\" | tr '\\n' ' ')"
            out += "  if [ -n \"\$wt_left\" ]; then echo \"WT fail ${host.pkg} still on: \$wt_left\"; else echo \"WT done ${host.pkg}\"; fi"
            out += "fi"
        }
        val m = sq(moduleDir)
        out += "rm -rf $m"
        out += "if [ -e $m ]; then echo \"WT fail module could not be removed\"; else echo \"WT module removed\"; fi"
        return out.joinToString("\n", postfix = "\n")
    }

    /** HyperOS's theme change broadcast, which its theme manager sends after the theme message. */
    const val THEME_CHANGED = "miui.intent.action.ACTION_THEME_CHANGED"

    /** What Refresh home screen runs as root: WaThemer's own class in app_process, then the broadcast once its theme message went. */
    fun refreshScript(apk: String): String = listOf(
        "echo \"WT root \$(id -u)\"",
        "wt_r=\$(CLASSPATH=${sq(apk)} app_process /system/bin $REFRESH_CLASS ${HOSTS.joinToString(" ") { sq(it.pkg) }} 2>&1)",
        "printf '%s\\n' \"\$wt_r\"",
        "case \"\$wt_r\" in *\"WT refresh config ok\"*) am broadcast --user 0 -a $THEME_CHANGED >/dev/null 2>&1 && echo \"WT refresh broadcast ok\" || echo \"WT refresh broadcast fail\" ;; esac",
    ).joinToString("\n", postfix = "\n")

    /** A single-quoted shell word; a value that could break out of the quotes is refused. */
    fun sq(value: String): String {
        require(value.isNotEmpty() && value.none { it == '\'' || it == '\n' || it == '\r' || it == '\u0000' }) { "not a safe shell word: $value" }
        return "'$value'"
    }

    // ── Reading the answers ──

    enum class State { DONE, SKIPPED, FAILED, NOT_TAKEN, SILENT }

    /** How one app came out, with the words Android gave when it refused. */
    class HostResult(val host: Host, val state: State, val detail: String)

    /** [root] is false when no script line came back as uid 0; [module] is "written", "removed", or the failure line itself, which starts "fail". */
    class Outcome(val root: Boolean, val hosts: List<HostResult>, val module: String?, val label: String?)

    private fun lines(output: String): List<String> =
        output.lineSequence().map { it.trimEnd('\r') }.filter { it.startsWith("WT ") }.map { it.removePrefix("WT ") }.toList()

    /** Reads a script's answer against the [plan] it was given; a clearing plan checks no lookups. */
    fun parse(output: String, plan: Plan): Outcome {
        val ls = lines(output)
        val root = ls.firstOrNull { it.startsWith("root ") }?.removePrefix("root ")?.trim() == "0"
        val hosts = HOSTS.map { host -> hostResult(ls, host, plan) }
        val module = ls.lastOrNull { it.startsWith("module ") || it.startsWith("fail module ") }
            ?.let { if (it.startsWith("module ")) it.removePrefix("module ").trim() else it.trim() }
        val label = ls.lastOrNull { it.startsWith("label ") }?.removePrefix("label ")?.trim()
        return Outcome(root, hosts, module, label)
    }

    private fun hostResult(ls: List<String>, host: Host, plan: Plan): HostResult {
        val pkg = host.pkg
        if (ls.any { it == "skip $pkg" }) return HostResult(host, State.SKIPPED, "")
        ls.firstOrNull { it.startsWith("fail $pkg ") || it == "fail $pkg" }?.let {
            return HostResult(host, State.FAILED, it.removePrefix("fail $pkg").trim())
        }
        if (ls.none { it == "done $pkg" }) return HostResult(host, State.SILENT, "")
        for ((tag, layer) in listOf("bg" to plan.background, "fg" to plan.foreground)) {
            if (layer == null) continue
            val printed = ls.firstOrNull { it.startsWith("look $pkg $tag ") || it == "look $pkg $tag" }
                ?.removePrefix("look $pkg $tag")?.trim()
                ?: return HostResult(host, State.NOT_TAKEN, "")
            if (!took(layer, printed)) return HostResult(host, State.NOT_TAKEN, printed)
        }
        return HostResult(host, State.DONE, "")
    }

    /** True when an Apply that lays something took on no app, so what it left must come off to match the WhatsApp's own it records. */
    fun undo(outcome: Outcome, plan: Plan): Boolean = outcome.root && !plan.clears && outcome.hosts.none { it.state == State.DONE }

    /** A clear came back clean: root answered, each app is back to its own icon or has none, and the module is gone. */
    private fun cleared(o: Outcome): Boolean = o.root && o.module == "removed" && o.hosts.all { it.state == State.DONE || it.state == State.SKIPPED }

    /** The line the page shows under Apply; [undone] is the answer of the clear run after an Apply that took nowhere. */
    fun summary(outcome: Outcome, plan: Plan, undone: Outcome? = null): String {
        if (!outcome.root) return "Root was refused. Allow WaThemer in your root manager, then try again."
        val parts = ArrayList<String>()
        if (outcome.hosts.all { it.state == State.SKIPPED }) {
            parts += "Neither WhatsApp nor WhatsApp Business is installed."
        } else {
            val done = outcome.hosts.filter { it.state == State.DONE }.map { it.host.name }
            if (done.isNotEmpty()) {
                val names = done.joinToString(" and ")
                parts += if (plan.clears) "$names: back to WhatsApp's own icon." else "$names: done."
            }
            for (r in outcome.hosts) {
                when (r.state) {
                    State.FAILED -> parts += "${r.host.name}: Android refused it" + (if (r.detail.isEmpty()) "." else " (${r.detail}).") +
                        (if (plan.clears) "" else " Its icon is WhatsApp's own.")
                    State.NOT_TAKEN -> parts += "${r.host.name}: Android kept WhatsApp's own icon."
                    State.SILENT -> parts += "${r.host.name}: no answer."
                    else -> Unit
                }
            }
        }
        val moduleFailed = outcome.module?.startsWith("fail") == true
        when {
            plan.clears -> if (moduleFailed) parts += "The boot module is still there; remove it in your root manager."
            undone != null -> {
                if (moduleFailed) parts += "The boot module could not be written."
                if (!cleared(undone)) parts += "Clearing what this Apply left failed; pick WhatsApp's own and Apply again."
            }
            moduleFailed -> parts += "The boot module could not be written, so the icon goes back to WhatsApp's own after a restart."
        }
        return parts.joinToString(" ")
    }

    // ── Refresh ──

    /** How Refresh home screen came out: [config] is "ok", "none", or "fail" with why; [broadcast] is "ok", "fail", or "none" when it was not sent. */
    class Refresh(val root: Boolean, val cleared: List<String>, val config: String, val broadcast: String)

    fun parseRefresh(output: String): Refresh {
        val ls = lines(output)
        val root = ls.firstOrNull { it.startsWith("root ") }?.removePrefix("root ")?.trim() == "0"
        val cleared = ls.filter { it.startsWith("refresh clear ") }
            .map { it.removePrefix("refresh clear ").split(' ', limit = 2) }
            .filter { it.size == 2 && it[1].startsWith("ok") }
            .map { it[0] }
        val config = ls.lastOrNull { it.startsWith("refresh config ") }?.removePrefix("refresh config ")?.trim() ?: "none"
        val broadcast = ls.lastOrNull { it.startsWith("refresh broadcast ") }?.removePrefix("refresh broadcast ")?.trim() ?: "none"
        return Refresh(root, cleared, config, broadcast)
    }

    fun refreshSummary(r: Refresh): String = when {
        !r.root -> "Root was refused. Allow WaThemer in your root manager, then try again."
        r.config.startsWith("ok") -> "Asked the home screen to reload WhatsApp's icon."
        r.config.startsWith("fail") -> "HyperOS refused the refresh" + r.config.removePrefix("fail").trim().let { if (it.isEmpty()) "." else " ($it)." }
        else -> "This phone has no HyperOS icon refresh."
    }
}

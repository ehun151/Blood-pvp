/*
 * bpvp
 *
 * 只保留战斗标记相关的三项行为：
 * 1. 玩家之间发生 PvP 时，双方进入 15 秒战斗状态，受击刷新；
 * 2. 首次进入/状态结束时通过 Combat 的 ActionBar 警告短暂提示；
 * 3. 战斗中退出服务器（含被踢出）时处决该玩家，死亡消息判给对手。
 *
 * 不包含发光、/pvp 切换、禁止飞行/传送、新手保护、罚款、数据库等机制。
 */

package phonon.pvp

import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.entity.AreaEffectCloud
import org.bukkit.entity.Entity
import org.bukkit.entity.Player
import org.bukkit.entity.Projectile
import org.bukkit.entity.TNTPrimed
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityDamageByEntityEvent
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.Plugin
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.scheduler.BukkitTask
import java.util.UUID

private const val TAG_DURATION_MS = 15_000L
private const val NOTICE_DURATION_MS = 2_000L
private const val NOTICE_ENTER = "你已进入pvp状态，请勿退出"
private const val NOTICE_LEAVE = "你已脱离pvp状态，可安全退出"

public class PvpPlugin: JavaPlugin() {

    override fun onEnable() {
        server.pluginManager.registerEvents(CombatTagListener(), this)
        CombatTagManager.start(this)
        logger.info("bpvp 已启用")
    }

    override fun onDisable() {
        CombatTagManager.stop()
        logger.info("bpvp 已卸载")
    }
}

private data class CombatTag(
    var expireAt: Long,
    var opponentId: UUID,
    var opponentName: String
)

private object CombatTagManager {

    private val tags = HashMap<UUID, CombatTag>()
    private val logoutExecutions = HashSet<UUID>()
    private var task: BukkitTask? = null

    fun start(plugin: Plugin) {
        task = Bukkit.getScheduler().runTaskTimer(plugin, Runnable { tick() }, 20L, 10L)
    }

    fun stop() {
        task?.cancel()
        task = null
        tags.clear()
        logoutExecutions.clear()
    }

    /**
     * 双方互相标记，受击刷新 15 秒
     */
    fun tag(attacker: Player, victim: Player) {
        tagOne(attacker, victim)
        tagOne(victim, attacker)
    }

    private fun tagOne(player: Player, opponent: Player) {
        val now = System.currentTimeMillis()
        val existing = tags[player.uniqueId]

        if ( existing === null ) {
            tags[player.uniqueId] = CombatTag(now + TAG_DURATION_MS, opponent.uniqueId, opponent.name)
            CombatActionBar.show(player, NOTICE_ENTER)
        }
        else {
            // 已在战斗中：只刷新时间与对手，不重复提示
            existing.expireAt = now + TAG_DURATION_MS
            existing.opponentId = opponent.uniqueId
            existing.opponentName = opponent.name
        }
    }

    /**
     * 只读查询：玩家当前是否处于战斗状态
     */
    fun isTagged(playerId: UUID): Boolean {
        return tags.containsKey(playerId)
    }

    /**
     * 正常死亡时静默清除标记
     */
    fun onDeath(player: Player) {
        tags.remove(player.uniqueId)
    }

    /**
     * 战斗中退出（下线/被踢）：处决并把击杀标记给对手
     */
    fun onQuit(player: Player) {
        val tag = tags.remove(player.uniqueId) ?: return

        val opponent = Bukkit.getPlayer(tag.opponentId)
        if ( opponent !== null && opponent.isOnline ) {
            // 标记击杀者，其他统计/死亡消息插件可读取
            player.killer = opponent
        }

        logoutExecutions.add(player.uniqueId)

        // 直接设为 0 血，绕过可被保护插件取消的伤害事件
        if ( !player.isDead ) {
            player.health = 0.0
        }
        if ( player.health > 0.0 ) {
            player.health = 0.0
        }

        // 若死亡事件没有触发，补发一次消息
        if ( logoutExecutions.remove(player.uniqueId) ) {
            Bukkit.getServer().broadcastMessage("${player.name}在战斗中退出服务器死亡")
        }

        // 立即写回玩家数据，确保重新上线时不是满血存活状态
        try {
            player.saveData()
        }
        catch ( _: Throwable ) {
        }
    }

    /**
     * 死亡事件中消费处决标记，返回是否来自退出处决
     */
    fun consumeLogoutExecution(playerId: UUID): Boolean {
        return logoutExecutions.remove(playerId)
    }

    private fun tick() {
        if ( tags.isEmpty() ) {
            return
        }

        val now = System.currentTimeMillis()
        val iterator = tags.entries.iterator()

        while ( iterator.hasNext() ) {
            val entry = iterator.next()
            if ( now >= entry.value.expireAt ) {
                iterator.remove()

                val player = Bukkit.getPlayer(entry.key)
                if ( player !== null && player.isOnline ) {
                    CombatActionBar.show(player, NOTICE_LEAVE)
                }
            }
        }
    }
}

/**
 * 对外只读接口：供其他插件（如 Combat）查询玩家是否处于 PvP 战斗状态。
 * 不修改任何战斗标记逻辑。
 */
public object PvpApi {

    @JvmStatic
    public fun isInCombat(player: Player): Boolean {
        return CombatTagManager.isTagged(player.uniqueId)
    }
}

private class CombatTagListener: Listener {

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onDamage(event: EntityDamageByEntityEvent) {
        val victim = event.entity as? Player ?: return
        val attacker = resolveAttacker(event.damager) ?: return

        if ( attacker.uniqueId == victim.uniqueId ) {
            return
        }
        if ( victim.isDead || attacker.isDead ) {
            return
        }

        CombatTagManager.tag(attacker, victim)
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onQuit(event: PlayerQuitEvent) {
        CombatTagManager.onQuit(event.player)
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    fun onDeath(event: PlayerDeathEvent) {
        val player = event.entity
        CombatTagManager.onDeath(player)

        if ( CombatTagManager.consumeLogoutExecution(player.uniqueId) ) {
            event.deathMessage(Component.text("${player.name}在战斗中退出服务器死亡"))
        }
    }

    /**
     * 把所有可归因到玩家的伤害来源解析成玩家：
     * 近战、枪械/弓箭/投掷物、TNT、滞留药水等
     */
    private fun resolveAttacker(damager: Entity): Player? {
        if ( damager is Player ) {
            return damager
        }
        if ( damager is Projectile ) {
            return damager.shooter as? Player
        }
        if ( damager is TNTPrimed ) {
            return damager.source as? Player
        }
        if ( damager is AreaEffectCloud ) {
            return damager.source as? Player
        }
        return null
    }
}

private object CombatActionBar {

    fun show(player: Player, text: String) {
        val combat = Bukkit.getPluginManager().getPlugin("Combat")

        if ( combat !== null ) {
            try {
                // 通过 Combat 自己的类加载器访问，避免跨插件类加载器差异
                val clazz = Class.forName(
                    "net.blood.combat.tasks.ActionBarManager",
                    false,
                    combat.javaClass.classLoader
                )
                val instance = clazz.getField("INSTANCE").get(null)
                val method = clazz.getMethod(
                    "showWarning",
                    Player::class.java,
                    String::class.java,
                    java.lang.Long.TYPE
                )
                method.invoke(instance, player, text, NOTICE_DURATION_MS)
                return
            }
            catch ( _: Throwable ) {
                // 反射失败时退回普通 ActionBar
            }
        }

        player.sendActionBar(Component.text(text))
    }
}

package com.hinnka.mycamera.data

import android.content.Context
import com.hinnka.mycamera.frame.FrameInfo
import com.hinnka.mycamera.frame.FrameManager
import com.hinnka.mycamera.frame.FrameRenderer
import com.hinnka.mycamera.gallery.GalleryRepository
import com.hinnka.mycamera.gallery.PhotoProcessor
import com.hinnka.mycamera.lut.LutImageProcessor
import com.hinnka.mycamera.lut.LutInfo
import com.hinnka.mycamera.lut.LutManager
import com.hinnka.mycamera.processor.DepthBokehProcessor
import com.hinnka.mycamera.raw.DcpInfo
import com.hinnka.mycamera.raw.DcpManager
import com.hinnka.mycamera.raw.RawNoiseProfileInfo
import com.hinnka.mycamera.raw.RawNoiseProfileManager
import com.hinnka.mycamera.utils.StartupTrace
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 内容仓库 - 单例模式
 *
 * 统一管理 LUT 和 Frame 的加载，避免重复创建实例
 * CameraViewModel 和 GalleryViewModel 共享同一个实例
 * 使用 StateFlow 实现响应式更新
 */
class ContentRepository private constructor(context: Context) {

    companion object {
        @Volatile
        private var INSTANCE: ContentRepository? = null

        fun getInstance(context: Context): ContentRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: ContentRepository(context.applicationContext).also {
                    INSTANCE = it
                }
            }
        }
    }

    private val appContext = context.applicationContext
    private fun <T> startupInit(name: String, block: () -> T): T =
        StartupTrace.measure("ContentRepository.$name") { block() }

    // The launcher needs only preferences. Defer camera assets, native processors and
    // gallery services until their first consumer. Lazy publication is synchronized and
    // subscribers always see populated catalogues, including on direct camera launches.
    val lutManager by lazy {
        startupInit("LutManager") { LutManager(appContext).apply { initialize() } }
    }
    val frameManager by lazy {
        startupInit("FrameManager") { FrameManager(appContext).apply { initialize() } }
    }
    val dcpManager by lazy { startupInit("DcpManager") { DcpManager(appContext) } }
    val rawNoiseProfileManager by lazy {
        startupInit("RawNoiseProfileManager") { RawNoiseProfileManager(appContext) }
    }
    private val imports by lazy { CustomImportManager(appContext) }
    val imageProcessor by lazy { LutImageProcessor(appContext) }
    val frameRenderer by lazy { FrameRenderer(appContext, lutManager) }
    val depthBokehProcessor by lazy { DepthBokehProcessor(appContext) }
    val userPreferencesRepository by lazy { UserPreferencesRepository(appContext) }
    val photoProcessor by lazy {
        PhotoProcessor(
            lutManager,
            imageProcessor,
            frameManager,
            frameRenderer,
            depthBokehProcessor,
            userPreferencesRepository,
        )
    }
    val galleryRepository by lazy { GalleryRepository(appContext) }

    private val _availableLuts by lazy { MutableStateFlow(lutManager.getAvailableLuts()) }
    val availableLuts: StateFlow<List<LutInfo>> by lazy { _availableLuts.asStateFlow() }
    private val _availableFrames by lazy { MutableStateFlow(frameManager.getAvailableFrames()) }
    val availableFrames: StateFlow<List<FrameInfo>> by lazy { _availableFrames.asStateFlow() }
    private val _availableDcps by lazy { MutableStateFlow(dcpManager.getAvailableDcps()) }
    val availableDcps: StateFlow<List<DcpInfo>> by lazy { _availableDcps.asStateFlow() }
    private val _availableRawNoiseProfiles by lazy { MutableStateFlow(rawNoiseProfileManager.getAvailableProfiles()) }
    val availableRawNoiseProfiles: StateFlow<List<RawNoiseProfileInfo>> by lazy {
        _availableRawNoiseProfiles.asStateFlow()
    }

    /**
     * 获取可用 LUT 列表（用于一次性获取）
     */
    fun getAvailableLuts(): List<LutInfo> = _availableLuts.value

    /**
     * 获取可用边框列表（用于一次性获取）
     */
    fun getAvailableFrames(): List<FrameInfo> = _availableFrames.value

    fun getAvailableDcps(): List<DcpInfo> = _availableDcps.value

    fun getAvailableRawNoiseProfiles(): List<RawNoiseProfileInfo> =
        _availableRawNoiseProfiles.value

    /**
     * 获取自定义导入管理器
     */
    fun getCustomImportManager(): CustomImportManager = imports

    /**
     * 刷新自定义内容
     * 更新后会自动通知所有订阅者
     */
    fun refreshCustomContent() {
        lutManager.initialize()
        frameManager.initialize()
        _availableLuts.value = lutManager.getAvailableLuts()
        _availableFrames.value = frameManager.getAvailableFrames()
        _availableDcps.value = dcpManager.getAvailableDcps()
        _availableRawNoiseProfiles.value = rawNoiseProfileManager.getAvailableProfiles()
    }
}

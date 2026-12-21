package com.autonoumus.ai.aitutormathhelpertimeline.ui.scan

import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.UserPreferencesRepository
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.PermissionGate
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentScanBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemScanTipBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetScanFailedBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetScanHelpBinding
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.BottomNav
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.applyBrandGradient
import com.autonoumus.ai.aitutormathhelpertimeline.ui.form.OptionsSheet
import com.autonoumus.ai.aitutormathhelpertimeline.ui.form.ToolConfigs
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Scan & Solve tab: take or pick a photo of a question, then the answer opens in the chat. */
@AndroidEntryPoint
class ScanFragment : Fragment() {

    private enum class Mode(
        val feature: Feature,
        @StringRes val hint: Int,
        @DrawableRes val shutter: Int,
        @DrawableRes val icon: Int,
        @StringRes val title: Int,
    ) {
        TRANSLATE(Feature.SCAN_TRANSLATE, 0, R.drawable.bg_shutter_translate, R.drawable.ic_mode_translate, R.string.scan_mode_translate),
        GENERAL(Feature.SCAN_GENERAL, R.string.scan_hint_general, R.drawable.bg_shutter_general, R.drawable.ic_mode_general, R.string.scan_mode_general),
        MATH(Feature.SCAN_MATH, R.string.scan_hint_math, R.drawable.bg_shutter_math, R.drawable.ic_mode_math, R.string.scan_mode_math),
    }

    private val viewModel: ScanViewModel by viewModels()
    private var _binding: FragmentScanBinding? = null
    private val binding get() = _binding!!
    private var mode = Mode.GENERAL
    private var targetLanguage = "English"
    private var imageCapture: ImageCapture? = null
    /** The bound camera: its torch is the light for scanning paper (stays on while aiming). */
    private var boundCamera: androidx.camera.core.Camera? = null

    /**
     * Flash button: OFF -> AUTO -> ON.
     * AUTO = the flash fires at the moment of the photo only when the page is too dark (the camera decides).
     * ON = torch, lights the page while aiming and for the photo.
     * AUTO is skipped on phones whose camera does not offer auto flash.
     */
    private enum class Light { OFF, AUTO, ON }
    private var light = Light.OFF
    private var autoFlashSupported = false

    @Inject lateinit var preferences: UserPreferencesRepository

    /** Figma camera permission dialog (2221:12402) -> system dialog -> Settings if turned off for good. */
    private val camera = PermissionGate(this, PermissionGate.Kind.CAMERA) { preferences }

    private fun askCamera() = camera.request { showCamera(true) }

    private fun onEvent(event: ScanEvent) {
        when (event) {
            is ScanEvent.Review -> showReview(event)
            ScanEvent.Failed -> {
                hideReview()
                showScanFailed()
            }
            ScanEvent.NoText -> {
                hideReview()
                showScanFailed(R.string.scan_no_text_title, R.string.scan_no_text_body)
            }
            ScanEvent.Blurry -> {
                hideReview()
                showScanFailed(R.string.scan_blurry_title, R.string.scan_blurry_body)
            }
            is ScanEvent.NoMath -> {
                hideReview()
                showNoMath(event.path)
            }
            is ScanEvent.Open -> {
                hideReview()
                openAnswer(event.path)
            }
        }
    }

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.picked(uri)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentScanBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val nav = findNavController()
        binding.proButton.clipToOutline = true
        binding.proButton.setOnClickListener { nav.navigate(R.id.purchaseFragment) }
        binding.hiTitle.applyBrandGradient()

        BottomNav.bind(
            nav = binding.bottomNav,
            selected = BottomNav.Tab.SCAN,
            onTab = { tab ->
                when (tab) {
                    BottomNav.Tab.TOOLS -> nav.popBackStack(R.id.toolsFragment, false)
                    BottomNav.Tab.HISTORY -> nav.navigate(R.id.historyFragment)
                    BottomNav.Tab.SCAN -> Unit
                }
            },
            onTutor = { nav.navigate(R.id.chatFragment, bundleOf("featureId" to Feature.AI_TUTOR.id)) },
        )

        binding.modeTranslate.setOnClickListener { setMode(Mode.TRANSLATE) }
        binding.modeGeneral.setOnClickListener { setMode(Mode.GENERAL) }
        binding.modeMath.setOnClickListener { setMode(Mode.MATH) }
        binding.hintPill.setOnClickListener { if (mode == Mode.TRANSLATE) pickLanguage() }
        binding.shutter.setOnClickListener { capture() }
        binding.gallery.setOnClickListener { pickGallery() }
        binding.flash.setOnClickListener { cycleLight() }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, closeReview)
        binding.reviewBack.setOnClickListener { hideReview() }
        binding.retake.setOnClickListener { hideReview() }
        binding.rotate.setOnClickListener { rotateReview() }
        binding.confirm.setOnClickListener { confirmReview() }
        binding.reviewHelp.setOnClickListener { showHelp() }

        binding.homeCamera.setOnClickListener { askCamera() }
        binding.homeGallery.setOnClickListener { pickGallery() }
        // "What can I help with?" chips (Figma 2221:12218)
        binding.trySolve.setOnClickListener {
            setMode(Mode.GENERAL)
            askCamera()
        }
        binding.tryExplainImage.setOnClickListener {
            setMode(Mode.GENERAL)
            pickGallery()
        }
        binding.trySummarize.setOnClickListener {
            nav.navigate(R.id.toolFormFragment, bundleOf("featureId" to Feature.SUMMARIZER.id))
        }
        binding.tryScanProblem.setOnClickListener {
            setMode(Mode.MATH)
            askCamera()
        }

        setMode(mode)
        // Figma: hint pill 24 dp above the frame (pill 188-225, frame 249 = 201 below the status bar),
        // frame 348 tall. On short screens the frame moves up and the pill moves with it, so the pill
        // never sits on the camera image; if there is still not enough room the frame gets shorter.
        // Recalculated whenever the controls are laid out: when the screen opens without camera
        // permission they are hidden (top = 0), and the frame must be placed again once they show.
        binding.controls.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            // Posted: the pill's margin must not change in the middle of a layout pass.
            if (top != oldTop || bottom != oldBottom) binding.root.post { layoutFrame() }
        }

        // Capture results must be collected whether or not the camera was allowed before this screen opened
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.capturing.collect { binding.shutter.isEnabled = !it } }
                launch { viewModel.events.collect { onEvent(it) } }
            }
        }

        showCamera(camera.isGranted())
    }

    private fun layoutFrame() {
        val b = _binding ?: return
        // Hidden or not measured yet: nothing to fit against.
        if (!b.cameraGroup.isVisible || b.controls.height == 0 || b.controls.top <= 0) return
        val density = resources.displayMetrics.density
        val bottomLimit = b.controls.top / density - FRAME_TO_CONTROLS
        val minTop = PILL_MIN_TOP + PILL_HEIGHT + PILL_TO_FRAME
        val top = (bottomLimit - FRAME_HEIGHT).coerceIn(minTop, FRAME_TOP)
        val height = (bottomLimit - top).coerceIn(FRAME_MIN_HEIGHT, FRAME_HEIGHT)
        b.overlay.frameTopDp = top
        b.overlay.frameHeightDp = height
        b.hintPill.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = ((top - PILL_TO_FRAME - PILL_HEIGHT) * density).toInt()
        }
    }

    override fun onResume() {
        super.onResume()
        // Back from Settings with the camera turned on: show the camera without asking again.
        val b = _binding ?: return
        if (!b.cameraGroup.isVisible && camera.isGranted()) showCamera(true)
    }

    private fun showCamera(granted: Boolean) {
        binding.cameraGroup.isVisible = granted
        binding.homeGroup.isVisible = !granted
        if (granted) startCamera()
    }

    private fun startCamera() {
        val context = requireContext()
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(binding.preview.surfaceProvider) }
            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setFlashMode(ImageCapture.FLASH_MODE_OFF) // set from [light] in applyLight()
                .build()
            imageCapture = capture
            val bound = runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(viewLifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
            }.getOrNull()
            boundCamera = bound
            val b = _binding ?: return@addListener
            val hasFlash = bound?.cameraInfo?.hasFlashUnit() == true
            // No flash on this phone (or no camera): hide the button instead of a button that does nothing.
            b.flash.isVisible = hasFlash
            autoFlashSupported = hasFlash && bound != null && supportsAutoFlash(bound)
            if (!hasFlash) light = Light.OFF
            if (light == Light.AUTO && !autoFlashSupported) light = Light.OFF
            // Also brings the light back when returning to the screen with it on.
            applyLight()
        }, ContextCompat.getMainExecutor(context))
    }

    private fun setMode(newMode: Mode) {
        mode = newMode
        val labels = mapOf(Mode.TRANSLATE to binding.modeTranslate, Mode.GENERAL to binding.modeGeneral, Mode.MATH to binding.modeMath)
        labels.forEach { (m, label) ->
            label.setTextColor(requireContext().getColor(if (m == newMode) R.color.text_title else R.color.text_transparent))
        }
        binding.shutter.setBackgroundResource(newMode.shutter)
        binding.shutter.setImageResource(newMode.icon)
        binding.hintChevron.isVisible = newMode == Mode.TRANSLATE
        binding.hintText.text = if (newMode == Mode.TRANSLATE) languageLabel() else getString(newMode.hint)
        // Slide the labels so the selected one sits over the shutter, like the Figma carousel.
        binding.modes.doOnLayout {
            val selected = labels.getValue(newMode)
            val target = binding.root.width / 2f - (selected.left + selected.width / 2f)
            binding.modes.animate().translationX(target).setDuration(180).start()
        }
    }

    private fun languageLabel(): CharSequence {
        val prefix = getString(R.string.scan_target_language)
        return SpannableStringBuilder("$prefix $targetLanguage").apply {
            setSpan(ForegroundColorSpan(requireContext().getColor(R.color.text_transparent)), 0, prefix.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    /** "Select Language" sheet with flags and search (Figma 2132:10445). */
    private fun pickLanguage() {
        OptionsSheet.show(
            context = requireContext(),
            title = getString(R.string.scan_select_language),
            options = ToolConfigs.LANGUAGES,
            selected = targetLanguage,
            searchable = true,
            allowOther = false,
        ) {
            targetLanguage = it
            _binding?.hintText?.text = languageLabel()
        }
    }

    private fun cycleLight() {
        if (boundCamera?.cameraInfo?.hasFlashUnit() != true) return
        light = when (light) {
            Light.OFF -> if (autoFlashSupported) Light.AUTO else Light.ON
            Light.AUTO -> Light.ON
            Light.ON -> Light.OFF
        }
        applyLight()
    }

    /** Torch only in ON; photo flash AUTO only in AUTO (ON already lights the photo with the torch). */
    private fun applyLight() {
        boundCamera?.cameraControl?.enableTorch(light == Light.ON)
        imageCapture?.flashMode = if (light == Light.AUTO) ImageCapture.FLASH_MODE_AUTO else ImageCapture.FLASH_MODE_OFF
        val b = _binding ?: return
        b.flash.setImageResource(
            when (light) {
                Light.OFF -> R.drawable.ic_flash_off
                Light.AUTO -> R.drawable.ic_flash_auto
                Light.ON -> R.drawable.ic_flash_on
            }
        )
        // Says the current state; a tap moves to the next one.
        b.flash.contentDescription = getString(
            when (light) {
                Light.OFF -> R.string.cd_flash_off
                Light.AUTO -> R.string.cd_flash_auto
                Light.ON -> R.string.cd_flash_on
            }
        )
        b.flash.alpha = 1f
    }

    /** True when the back camera offers "flash only when dark" (Camera2 AE mode ON_AUTO_FLASH). */
    @androidx.annotation.OptIn(markerClass = [androidx.camera.camera2.interop.ExperimentalCamera2Interop::class])
    private fun supportsAutoFlash(cam: androidx.camera.core.Camera): Boolean = runCatching {
        val modes = androidx.camera.camera2.interop.Camera2CameraInfo.from(cam.cameraInfo)
            .getCameraCharacteristic(android.hardware.camera2.CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES)
        modes?.contains(android.hardware.camera2.CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH) == true
    }.getOrDefault(false)

    private fun pickGallery() {
        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    private fun capture() {
        val capture = imageCapture ?: return
        viewModel.startCapture()
        // Measured now, on the main thread; the photo is decoded and cut in the background.
        val frame = binding.overlay.frame
        val geometry = FrameGeometry(binding.preview.width, binding.preview.height, frame.left, frame.top, frame.width(), frame.height())
        capture.takePicture(ContextCompat.getMainExecutor(requireContext()), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) = viewModel.captured(image, geometry)

            override fun onError(exception: ImageCaptureException) = viewModel.captureFailed()
        })
    }

    // --- Check the text, Scanning..., Unable to detect ---

    private var reviewPath: String? = null
    private val closeReview = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = hideReview()
    }

    /** "Check the text" (Figma 2084:8854): the cropped photo with Retake, confirm and Rotate. */
    private fun showReview(review: ScanEvent.Review) {
        val b = _binding ?: return
        reviewPath = review.path
        closeReview.isEnabled = true
        b.reviewGroup.isVisible = true
        b.reviewTitle.setText(mode.title)
        b.reviewPill.setText(if (mode == Mode.TRANSLATE) R.string.scan_check_text else R.string.scan_crop_one)
        b.reviewPill.setBackgroundResource(R.drawable.bg_toast)
        b.reviewPill.setTextColor(requireContext().getColor(R.color.text_title))
        b.reviewActions.isVisible = true
        b.scanLine.stop()
        // Same place and size as the yellow frame on the camera.
        val frame = b.overlay.frame
        if (frame.width() > 0) {
            b.reviewFrame.updateLayoutParams<FrameLayout.LayoutParams> {
                width = frame.width().toInt()
                height = frame.height().toInt()
                topMargin = frame.top.toInt()
            }
            // Pill 24 dp above the photo, like on the camera (Figma Toast y 188, frame y 249)
            val density = resources.displayMetrics.density
            b.reviewPill.updateLayoutParams<FrameLayout.LayoutParams> {
                topMargin = (frame.top - (PILL_TO_FRAME + PILL_HEIGHT) * density).toInt()
            }
        }
        b.reviewImage.setBitmap(review.photo)
    }

    private fun hideReview() {
        viewModel.cancelScan()
        closeReview.isEnabled = false
        _binding?.reviewGroup?.isVisible = false
        _binding?.scanLine?.stop()
    }

    private fun rotateReview() {
        reviewPath?.let { viewModel.rotate(it) }
    }

    /** "Scanning..." (Figma 2218:9754): checks there is readable text before asking the AI. */
    private fun confirmReview() {
        val b = _binding ?: return
        // Keep only what is inside the crop frame.
        val path = reviewPath ?: return
        b.reviewImage.locked = true
        b.reviewPill.setText(R.string.scan_scanning)
        // Figma Toast 2086:9291: red gradient, black text
        b.reviewPill.setBackgroundResource(R.drawable.bg_toast_red)
        b.reviewPill.setTextColor(Color.BLACK)
        b.reviewActions.isVisible = false
        // Keeps sweeping over the photo until the result (or failure) closes this view
        b.scanLine.start(travel = b.reviewFrame.height.toFloat())

        viewModel.scan(path, area = b.reviewImage.cropArea(), trustEmpty = mode == Mode.GENERAL, math = mode == Mode.MATH)
    }

    /** Math mode with notes but no math: send it as a General question, or retake. */
    private fun showNoMath(path: String) {
        val dialog = BottomSheetDialog(requireContext())
        val sheet = SheetScanFailedBinding.inflate(layoutInflater)
        dialog.setContentView(sheet.root)
        (sheet.root.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        sheet.failedTitle.setText(R.string.scan_no_math_title)
        sheet.failedBody.setText(R.string.scan_no_math_body)
        sheet.retakePhoto.setText(R.string.scan_use_general)
        sheet.retakePhoto.setOnClickListener {
            dialog.dismiss()
            findNavController().navigate(R.id.chatFragment, bundleOf("featureId" to Feature.SCAN_GENERAL.id, "imagePath" to path))
        }
        sheet.needHelp.setText(R.string.scan_retake_photo)
        sheet.needHelp.paintFlags = sheet.needHelp.paintFlags or Paint.UNDERLINE_TEXT_FLAG
        sheet.needHelp.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    /** "Unable to detect the content" (Figma 2185:16489), or why: empty page, blurry photo. */
    private fun showScanFailed(@androidx.annotation.StringRes title: Int = R.string.scan_failed_title, @androidx.annotation.StringRes body: Int = R.string.scan_failed_body) {
        val dialog = BottomSheetDialog(requireContext())
        val sheet = SheetScanFailedBinding.inflate(layoutInflater)
        dialog.setContentView(sheet.root)
        (sheet.root.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        sheet.failedTitle.setText(title)
        sheet.failedBody.setText(body)
        sheet.retakePhoto.setOnClickListener { dialog.dismiss() }
        sheet.needHelp.paintFlags = sheet.needHelp.paintFlags or Paint.UNDERLINE_TEXT_FLAG
        sheet.needHelp.setOnClickListener {
            dialog.dismiss()
            showHelp()
        }
        dialog.show()
    }

    /** Help: tips for effective questions (Figma 2086:9241). */
    private fun showHelp() {
        val dialog = BottomSheetDialog(requireContext())
        val sheet = SheetScanHelpBinding.inflate(layoutInflater)
        dialog.setContentView(sheet.root)
        (sheet.root.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        val density = resources.displayMetrics.density
        resources.getStringArray(R.array.scan_tips).forEachIndexed { i, tip ->
            val row = ItemScanTipBinding.inflate(layoutInflater, sheet.tips, false)
            row.number.text = (i + 1).toString()
            row.text.text = tip
            val image = HELP_IMAGES.getOrNull(i)
            row.image.isVisible = image != null
            if (image != null) row.image.setImageResource(image)
            if (i >= 2) {
                // Good / bad pair: the export includes the ✓ / ✗ badges, 8 dp above and 9 dp to the
                // right of the photos (Figma 2218:9885), and the 1 dp outside strokes.
                row.image.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    topMargin = (4 * density).toInt()
                    marginStart = (-1 * density).toInt()
                    marginEnd = (-9 * density).toInt()
                }
            }
            sheet.tips.addView(row.root)
        }
        // Open fully: the tips are longer than the default half-height sheet.
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.show()
    }

    private fun openAnswer(path: String) {
        findNavController().navigate(
            R.id.chatFragment,
            bundleOf(
                "featureId" to mode.feature.id,
                "imagePath" to path,
                "targetLanguage" to if (mode == Mode.TRANSLATE) targetLanguage else null,
            ),
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        /** Example photos per help tip (Figma 2218:9871, 9878, 9885, 9899, 9913), 3x WebP. */
        val HELP_IMAGES = listOf(
            R.drawable.img_help_tip1,
            R.drawable.img_help_tip2,
            R.drawable.img_help_tip3,
            R.drawable.img_help_tip4,
            R.drawable.img_help_tip5,
        )
        /** Scan frame layout in dp (Figma "Scan & Solve" camera frames, minus the 48 dp status bar). */
        const val FRAME_TOP = 201f
        const val FRAME_HEIGHT = 348f
        const val FRAME_MIN_HEIGHT = 220f
        const val FRAME_TO_CONTROLS = 14f
        const val PILL_HEIGHT = 37f
        const val PILL_TO_FRAME = 24f
        /** Below the header with the PRO button (64 dp) */
        const val PILL_MIN_TOP = 72f
    }
}

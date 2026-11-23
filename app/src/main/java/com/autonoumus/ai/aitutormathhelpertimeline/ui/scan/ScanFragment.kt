package com.autonoumus.ai.aitutormathhelpertimeline.ui.scan

import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.core.view.updateLayoutParams
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ItemScanTipBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetScanFailedBinding
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.SheetScanHelpBinding
import com.autonoumus.ai.aitutormathhelpertimeline.ui.form.OptionsSheet
import com.autonoumus.ai.aitutormathhelpertimeline.ui.form.ToolConfigs
import com.google.android.gms.tasks.Tasks
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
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
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.core.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.core.util.ImageUtils
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.FragmentScanBinding
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.BottomNav
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.applyBrandGradient
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    private var _binding: FragmentScanBinding? = null
    private val binding get() = _binding!!
    private var mode = Mode.GENERAL
    private var targetLanguage = "English"
    private var imageCapture: ImageCapture? = null
    private var flashMode = ImageCapture.FLASH_MODE_AUTO

    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        showCamera(granted)
    }

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            viewLifecycleOwner.lifecycleScope.launch {
                val path = withContext(Dispatchers.IO) { ImageUtils.saveForUpload(requireContext(), uri) }
                if (path != null) showReview(path)
            }
        }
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
        binding.flash.setOnClickListener { cycleFlash() }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, closeReview)
        binding.reviewBack.setOnClickListener { hideReview() }
        binding.retake.setOnClickListener { hideReview() }
        binding.rotate.setOnClickListener { rotateReview() }
        binding.confirm.setOnClickListener { confirmReview() }
        binding.reviewHelp.setOnClickListener { showHelp() }

        binding.homeCamera.setOnClickListener { cameraPermission.launch(Manifest.permission.CAMERA) }
        binding.homeGallery.setOnClickListener { pickGallery() }
        // "What can I help with?" chips (Figma 2221:12218)
        binding.trySolve.setOnClickListener {
            setMode(Mode.GENERAL)
            cameraPermission.launch(Manifest.permission.CAMERA)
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
            cameraPermission.launch(Manifest.permission.CAMERA)
        }

        setMode(mode)
        // Keep the frame between the hint pill and the controls on short screens.
        binding.root.doOnLayout {
            val density = resources.displayMetrics.density
            val maxTop = (binding.controls.top - 14 * density - 348 * density) / density
            binding.overlay.frameTopDp = minOf(201f, maxOf(150f, maxTop))
        }

        val granted = ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        showCamera(granted)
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
                .setFlashMode(flashMode)
                .build()
            imageCapture = capture
            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(viewLifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
            }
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

    private fun cycleFlash() {
        flashMode = when (flashMode) {
            ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
            ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_OFF
            else -> ImageCapture.FLASH_MODE_AUTO
        }
        imageCapture?.flashMode = flashMode
        binding.flash.alpha = if (flashMode == ImageCapture.FLASH_MODE_OFF) 0.4f else 1f
    }

    private fun pickGallery() {
        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    private fun capture() {
        val capture = imageCapture ?: return
        binding.shutter.isEnabled = false
        capture.takePicture(ContextCompat.getMainExecutor(requireContext()), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val rotation = image.imageInfo.rotationDegrees
                val bitmap = image.toBitmap()
                image.close()
                viewLifecycleOwner.lifecycleScope.launch {
                    val path = withContext(Dispatchers.Default) { cropToFrame(bitmap, rotation) }
                    _binding?.shutter?.isEnabled = true
                    showReview(path)
                }
            }

            override fun onError(exception: ImageCaptureException) {
                _binding?.shutter?.isEnabled = true
            }
        })
    }

    /** Keeps only what is inside the yellow frame (the preview uses fill-center scaling). */
    private fun cropToFrame(source: Bitmap, rotation: Int): String {
        val rotated = if (rotation != 0) {
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
        } else source
        val view = binding.preview
        val frame = binding.overlay.frame
        val scale = maxOf(view.width / rotated.width.toFloat(), view.height / rotated.height.toFloat())
        val offsetX = (rotated.width * scale - view.width) / 2f
        val offsetY = (rotated.height * scale - view.height) / 2f
        val left = ((frame.left + offsetX) / scale).toInt().coerceIn(0, rotated.width - 1)
        val top = ((frame.top + offsetY) / scale).toInt().coerceIn(0, rotated.height - 1)
        val width = (frame.width() / scale).toInt().coerceIn(1, rotated.width - left)
        val height = (frame.height() / scale).toInt().coerceIn(1, rotated.height - top)
        val cropped = Bitmap.createBitmap(rotated, left, top, width, height)
        return ImageUtils.saveBitmap(requireContext(), cropped)
    }

    // --- Check the text, Scanning..., Unable to detect ---

    private var reviewPath: String? = null
    private var scanJob: Job? = null
    private val closeReview = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = hideReview()
    }

    /** "Check the text" (Figma 2084:8854): the cropped photo with Retake, confirm and Rotate. */
    private fun showReview(path: String) {
        val b = _binding ?: return
        reviewPath = path
        closeReview.isEnabled = true
        b.reviewGroup.isVisible = true
        b.reviewTitle.setText(mode.title)
        b.reviewPill.setText(if (mode == Mode.TRANSLATE) R.string.scan_check_text else R.string.scan_crop_one)
        b.reviewPill.setBackgroundResource(R.drawable.bg_toast)
        b.reviewActions.isVisible = true
        b.scanLine.isVisible = false
        // Same place and size as the yellow frame on the camera.
        val frame = b.overlay.frame
        if (frame.width() > 0) {
            b.reviewFrame.updateLayoutParams<FrameLayout.LayoutParams> {
                width = frame.width().toInt()
                height = frame.height().toInt()
                topMargin = frame.top.toInt()
            }
        }
        b.reviewImage.setBitmap(BitmapFactory.decodeFile(path))
    }

    private fun hideReview() {
        scanJob?.cancel()
        closeReview.isEnabled = false
        _binding?.reviewGroup?.isVisible = false
        _binding?.scanLine?.animate()?.cancel()
    }

    private fun rotateReview() {
        val path = reviewPath ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val rotated = withContext(Dispatchers.Default) {
                BitmapFactory.decodeFile(path)?.let { ImageUtils.saveBitmap(requireContext(), it, rotation = 90f) }
            } ?: return@launch
            showReview(rotated)
        }
    }

    /** "Scanning..." (Figma 2218:9754): checks there is readable text before asking the AI. */
    private fun confirmReview() {
        val b = _binding ?: return
        // Keep only what is inside the crop frame.
        val path = b.reviewImage.croppedBitmap()?.let { ImageUtils.saveBitmap(requireContext(), it) } ?: reviewPath ?: return
        b.reviewImage.locked = true
        b.reviewPill.setText(R.string.scan_scanning)
        b.reviewPill.setBackgroundResource(R.drawable.bg_toast_red)
        b.reviewActions.isVisible = false
        b.scanLine.isVisible = true
        b.scanLine.translationY = 0f
        b.scanLine.animate().translationY(b.reviewFrame.height.toFloat() - b.scanLine.height)
            .setDuration(900).withEndAction { _binding?.scanLine?.translationY = 0f }.start()

        scanJob = viewLifecycleOwner.lifecycleScope.launch {
            val started = System.currentTimeMillis()
            val text = withContext(Dispatchers.Default) {
                runCatching {
                    val bitmap = BitmapFactory.decodeFile(path)
                    val result = Tasks.await(
                        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(bitmap, 0)),
                    )
                    result.text
                }.getOrNull()
            }
            delay((1200 - (System.currentTimeMillis() - started)).coerceAtLeast(0))
            if (_binding == null) return@launch
            // The phone reads Latin script only, so "no text" is trusted only for General questions.
            // Translate (Urdu, Arabic, Chinese...) and Maths (handwriting, formulas) go to the AI,
            // which reads any script and says when a photo is unreadable.
            if (mode == Mode.GENERAL && text != null && text.isBlank()) {
                hideReview()
                showScanFailed()
            } else {
                hideReview()
                openAnswer(path)
            }
        }
    }

    /** "Unable to detect the content" (Figma 2185:16489). */
    private fun showScanFailed() {
        val dialog = BottomSheetDialog(requireContext())
        val sheet = SheetScanFailedBinding.inflate(layoutInflater)
        dialog.setContentView(sheet.root)
        (sheet.root.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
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
        resources.getStringArray(R.array.scan_tips).forEachIndexed { i, tip ->
            val row = ItemScanTipBinding.inflate(layoutInflater, sheet.tips, false)
            row.number.text = (i + 1).toString()
            row.text.text = tip
            sheet.tips.addView(row.root)
        }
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
}

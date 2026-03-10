package com.point

import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.sceneform.AnchorNode
import com.google.ar.sceneform.Node
import com.google.ar.sceneform.math.Quaternion
import com.google.ar.sceneform.math.Vector3
import com.google.ar.sceneform.rendering.Color
import com.google.ar.sceneform.rendering.MaterialFactory
import com.google.ar.sceneform.rendering.ShapeFactory
import com.google.ar.sceneform.rendering.ViewRenderable
import com.google.ar.sceneform.ux.ArFragment

class MainActivity : AppCompatActivity() {

    private lateinit var arFragment: ArFragment
    private lateinit var tvHint: TextView
    private lateinit var tvLastSegment: TextView
    private lateinit var tvTotalDistance: TextView
    private lateinit var tvPointCount: TextView

    data class PointRecord(
        val anchorNode: AnchorNode,
        val sphereNode: Node? = null,
        var lineNode: Node? = null,
        var labelNode: Node? = null,
        val segmentDistance: Float = 0f
    )

    private val points = mutableListOf<PointRecord>()
    private var totalDistance = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        arFragment = supportFragmentManager
            .findFragmentById(R.id.arFragment) as ArFragment

        tvHint = findViewById(R.id.tvHint)
        tvLastSegment = findViewById(R.id.tvLastSegment)
        tvTotalDistance = findViewById(R.id.tvTotalDistance)
        tvPointCount = findViewById(R.id.tvPointCount)

        arFragment.setOnTapArPlaneListener { hitResult, plane, _ ->
            onPlaneTapped(hitResult, plane)
        }

        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnClear)
            .setOnClickListener { clearAll() }

        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnUndo)
            .setOnClickListener { undoLast() }
    }

    private fun onPlaneTapped(hitResult: HitResult, plane: Plane) {
        val anchor = hitResult.createAnchor()
        val anchorNode = AnchorNode(anchor).apply {
            setParent(arFragment.arSceneView.scene)
        }

        createSphere(anchorNode) { sphereNode ->

            var segDist = 0f

            val record = PointRecord(
                anchorNode = anchorNode,
                sphereNode = sphereNode,
                segmentDistance = 0f
            )

            if (points.isNotEmpty()) {
                val prevAnchor = points.last().anchorNode
                val startPos = prevAnchor.worldPosition
                val endPos = anchorNode.worldPosition

                segDist = Vector3.subtract(endPos, startPos).length()
                totalDistance += segDist

                drawLine(startPos, endPos) { lineNode ->
                    record.lineNode = lineNode
                }

                drawDistanceLabel(startPos, endPos, segDist) { labelNode ->
                    record.labelNode = labelNode
                }
            }

            val finalRecord = record.copy(segmentDistance = segDist)
            points.add(finalRecord)

            updateUI(segDist)
        }
    }

    private fun createSphere(parent: AnchorNode, callback: (Node) -> Unit) {
        MaterialFactory.makeOpaqueWithColor(this, Color(0.9f, 0.1f, 0.1f, 1.0f))
            .thenAccept { material ->
                val sphere = ShapeFactory.makeSphere(
                    0.015f,
                    Vector3.zero(),
                    material
                )
                val node = Node().apply {
                    renderable = sphere
                    setParent(parent)
                }
                callback(node)
            }
    }

    private fun drawLine(start: Vector3, end: Vector3, callback: (Node) -> Unit) {
        val diff = Vector3.subtract(end, start)
        val distance = diff.length()
        val direction = diff.normalized()
        val rotation = Quaternion.lookRotation(direction, Vector3.up())
        val midPoint = Vector3.add(start, diff.scaled(0.5f))

        MaterialFactory.makeOpaqueWithColor(this, Color(1.0f, 0.84f, 0.0f, 1.0f))
            .thenAccept { material ->
                val cube = ShapeFactory.makeCube(
                    Vector3(0.004f, 0.004f, distance),
                    Vector3.zero(),
                    material
                )
                val lineNode = Node().apply {
                    renderable = cube
                    setParent(arFragment.arSceneView.scene)
                    worldPosition = midPoint
                    worldRotation = rotation
                }
                callback(lineNode)
            }
    }

    private fun drawDistanceLabel(
        start: Vector3,
        end: Vector3,
        distance: Float,
        callback: (Node) -> Unit
    ) {
        val diff = Vector3.subtract(end, start)
        val midPoint = Vector3.add(start, diff.scaled(0.5f))

        ViewRenderable.builder()
            .setView(this, R.layout.distance_label)
            .build()
            .thenAccept { renderable ->
                val textView = renderable.view.findViewById<TextView>(R.id.tvLabel)
                val cm = distance * 100f
                textView.text = String.format("%.1f см", cm)

                renderable.isShadowCaster = false
                renderable.isShadowReceiver = false

                val labelNode = Node().apply {
                    this.renderable = renderable
                    setParent(arFragment.arSceneView.scene)
                    worldPosition = Vector3(
                        midPoint.x,
                        midPoint.y + 0.05f,
                        midPoint.z
                    )
                }
                callback(labelNode)
            }
    }

    private fun updateUI(lastSegment: Float) {
        val count = points.size
        tvPointCount.text = "Точек: $count"

        if (lastSegment > 0f) {
            tvLastSegment.text = String.format(
                "Последний отрезок: %.1f см", lastSegment * 100f
            )
        } else {
            tvLastSegment.text = "Последний отрезок: —"
        }

        tvTotalDistance.text = String.format(
            "Общее расстояние: %.1f см", totalDistance * 100f
        )

        tvHint.text = if (count == 0) {
            "Нажмите на плоскость для установки точки"
        } else {
            "Нажмите ещё раз для следующей точки"
        }
    }

    private fun undoLast() {
        if (points.isEmpty()) {
            Toast.makeText(this, "Нет точек для отмены", Toast.LENGTH_SHORT).show()
            return
        }

        val last = points.removeAt(points.size - 1)

        last.lineNode?.setParent(null)
        last.labelNode?.setParent(null)
        last.anchorNode.anchor?.detach()
        last.anchorNode.setParent(null)

        totalDistance -= last.segmentDistance
        if (totalDistance < 0f) totalDistance = 0f

        val lastSeg = if (points.isNotEmpty()) points.last().segmentDistance else 0f
        updateUI(lastSeg)
    }

    private fun clearAll() {
        points.forEach { record ->
            record.lineNode?.setParent(null)
            record.labelNode?.setParent(null)
            record.anchorNode.anchor?.detach()
            record.anchorNode.setParent(null)
        }
        points.clear()
        totalDistance = 0f
        updateUI(0f)
        Toast.makeText(this, "Все точки удалены", Toast.LENGTH_SHORT).show()
    }
}

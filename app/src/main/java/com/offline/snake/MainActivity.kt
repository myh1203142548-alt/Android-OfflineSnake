package com.offline.snake

import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.offline.snake.model.Direction
import com.offline.snake.ui.SnakeApp
import com.offline.snake.viewmodel.SnakeViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: SnakeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            SnakeApp(viewModel = viewModel)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> {
                viewModel.onDirection(Direction.UP)
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S -> {
                viewModel.onDirection(Direction.DOWN)
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> {
                viewModel.onDirection(Direction.LEFT)
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> {
                viewModel.onDirection(Direction.RIGHT)
                true
            }
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_P -> {
                viewModel.togglePause()
                true
            }
            KeyEvent.KEYCODE_ENTER -> {
                viewModel.startGame()
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }
}

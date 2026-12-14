package com.zfdang.chess.views;


import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.util.Log;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import androidx.annotation.NonNull;

import com.zfdang.chess.controllers.GameController;
import com.zfdang.chess.gamelogic.Board;
import com.zfdang.chess.gamelogic.Game;
import com.zfdang.chess.gamelogic.Move;
import com.zfdang.chess.gamelogic.Piece;
import com.zfdang.chess.gamelogic.Position;
import com.zfdang.chess.utils.ArrowShape;

import java.util.List;


/**
 * E-ink oriented board view: high-contrast black/white drawing, and redraw only when
 * {@link #requestRender()} is called (no continuous 10fps refresh loop).
 */
public class ChessView extends SurfaceView implements SurfaceHolder.Callback {
    public ChessViewThread thread;

    protected static class XYCoord {
        public int x;
        public int y;
        public XYCoord(int x, int y) { this.x = x; this.y = y; }
    }

    final int MAX_SUGGESTED_MOVES = 5;

    // Board geometry (logical units before scaleRatio). Same grid as upstream.
    public static final int BOARD_WIDTH = 1240;
    public static final int BOARD_HEIGHT = 1340;
    static final int BOARD_PIECE_SIZE = 110;
    static final int BOARD_X_OFFSET = 22;
    static final int BOARD_Y_OFFSET = 5;
    static final int BOARD_GRID_INTERVAL = 136;

    public Rect destBoardRect;

    private final Rect tmpDestRect = new Rect();
    private final Paint boardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pieceRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pieceFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pieceTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint markerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint suggestionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint historyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint numberPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint statePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrowPath = new Path();
    private final ArrowShape arrowShape = new ArrowShape();
    private final DashPathEffect suggestionDash = new DashPathEffect(new float[]{18f, 14f}, 0f);
    private final Object renderLock = new Object();
    private volatile boolean dirty = true;

    public int Board_width, Board_height;
    public float scaleRatio;

    public GameController controller;

    public ChessView(Context context, GameController controller) {
        super(context);
        this.controller = controller;
        getHolder().addCallback(this);
        setWillNotDraw(true);

        boardPaint.setStyle(Paint.Style.STROKE);
        boardPaint.setColor(Color.BLACK);
        boardPaint.setStrokeWidth(3f);

        pieceRingPaint.setStyle(Paint.Style.STROKE);
        pieceRingPaint.setColor(Color.BLACK);
        pieceRingPaint.setStrokeWidth(4f);

        pieceFillPaint.setStyle(Paint.Style.FILL);
        pieceFillPaint.setColor(Color.WHITE);

        pieceTextPaint.setStyle(Paint.Style.FILL);
        pieceTextPaint.setColor(Color.BLACK);
        pieceTextPaint.setTextAlign(Paint.Align.CENTER);
        pieceTextPaint.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));

        markerPaint.setStyle(Paint.Style.STROKE);
        markerPaint.setColor(Color.BLACK);
        markerPaint.setStrokeWidth(5f);

        suggestionPaint.setStyle(Paint.Style.STROKE);
        suggestionPaint.setColor(Color.BLACK);
        suggestionPaint.setStrokeWidth(5f);
        suggestionPaint.setPathEffect(suggestionDash);

        historyPaint.setStyle(Paint.Style.FILL);
        historyPaint.setColor(Color.BLACK);
        historyPaint.setAntiAlias(true);

        numberPaint.setStyle(Paint.Style.FILL);
        numberPaint.setColor(Color.BLACK);
        numberPaint.setTextAlign(Paint.Align.CENTER);
        numberPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

        statePaint.setStyle(Paint.Style.FILL);
        statePaint.setColor(Color.BLACK);
        statePaint.setTextAlign(Paint.Align.CENTER);
        statePaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
    }

    /** Ask the draw thread to paint one frame. Safe from any thread. */
    public void requestRender() {
        dirty = true;
        synchronized (renderLock) {
            renderLock.notifyAll();
        }
    }

    public void Draw(Canvas canvas) {
        Game game = controller.game;
        if (canvas == null || game == null || destBoardRect == null) {
            return;
        }

        canvas.drawColor(Color.WHITE);
        drawBoardGrid(canvas);

        Board board = game.currentBoard;
        showControllerState(canvas);

        for (int x = 0; x < Board.BOARD_PIECE_WIDTH; x++) {
            for (int y = 0; y < Board.BOARD_PIECE_HEIGHT; y++) {
                int piece = board.getPieceByPosition(x, y);
                if (Piece.isValid(piece)) {
                    drawPiece(canvas, piece, getDestRect(x, y, tmpDestRect));
                }
            }
        }

        Position startPos = game.startPos;
        if (startPos != null) {
            int piece = board.getPieceByPosition(startPos);
            if (Piece.isValid(piece)) {
                drawSelectionMarker(canvas, getDestRect(startPos.x, startPos.y, tmpDestRect));
                for (Position pos : game.possibleToPositions) {
                    drawMoveDot(canvas, getDestRect(pos.x, pos.y, tmpDestRect));
                }
            }
        }

        if (game.history.size() > 0) {
            DrawMoveHistory(canvas, game);
        }

        List<Move> suggestedMoves = game.suggestedMoves;
        for (int i = 0; i < suggestedMoves.size() && i < MAX_SUGGESTED_MOVES; i++) {
            Move move = suggestedMoves.get(i);
            DrawArrow(canvas, getCoordByPosition(move.fromPosition), getCoordByPosition(move.toPosition),
                    suggestionPaint, String.valueOf(i + 1), false);
        }
    }

    private void drawBoardGrid(Canvas canvas) {
        float left = Scale(BOARD_X_OFFSET + BOARD_PIECE_SIZE / 2f);
        float top = Scale(BOARD_Y_OFFSET + BOARD_PIECE_SIZE / 2f);
        float step = Scale(BOARD_GRID_INTERVAL);
        float right = left + step * 8f;
        float bottom = top + step * 9f;

        boardPaint.setStrokeWidth(Scale(4));
        canvas.drawRect(left, top, right, bottom, boardPaint);

        boardPaint.setStrokeWidth(Scale(2));
        for (int i = 1; i <= 8; i++) {
            float y = top + step * i;
            canvas.drawLine(left, y, right, y, boardPaint);
        }
        for (int i = 1; i <= 7; i++) {
            float x = left + step * i;
            // River gap: columns skip the center horizontal river except palace side lines
            canvas.drawLine(x, top, x, top + step * 4f, boardPaint);
            canvas.drawLine(x, top + step * 5f, x, bottom, boardPaint);
        }
        // River banks already drawn; draw left/right edges full height via outer rect.

        // Palaces
        canvas.drawLine(left + step * 3f, top, left + step * 5f, top + step * 2f, boardPaint);
        canvas.drawLine(left + step * 5f, top, left + step * 3f, top + step * 2f, boardPaint);
        canvas.drawLine(left + step * 3f, bottom, left + step * 5f, bottom - step * 2f, boardPaint);
        canvas.drawLine(left + step * 5f, bottom, left + step * 3f, bottom - step * 2f, boardPaint);

        // 楚河 / 汉界 labels
        float labelSize = Scale(36);
        statePaint.setTextSize(labelSize);
        float riverY = top + step * 4.5f - (statePaint.descent() + statePaint.ascent()) / 2f;
        canvas.drawText("楚 河", left + step * 2f, riverY, statePaint);
        canvas.drawText("汉 界", left + step * 6f, riverY, statePaint);
    }

    private void drawPiece(Canvas canvas, int piece, Rect dest) {
        float cx = dest.exactCenterX();
        float cy = dest.exactCenterY();
        float radius = Math.min(dest.width(), dest.height()) * 0.42f;

        // White fill keeps overlapping arrows readable under the piece.
        pieceFillPaint.setColor(Color.WHITE);
        canvas.drawCircle(cx, cy, radius, pieceFillPaint);

        pieceRingPaint.setStrokeWidth(Scale(4));
        canvas.drawCircle(cx, cy, radius, pieceRingPaint);

        if (Piece.isBlack(piece)) {
            // Double ring = black side (readable without color).
            canvas.drawCircle(cx, cy, radius - Scale(8), pieceRingPaint);
        }

        Character name = Piece.getNameByValue(piece);
        pieceTextPaint.setTextSize(radius * 1.15f);
        float textY = cy - (pieceTextPaint.descent() + pieceTextPaint.ascent()) / 2f;
        canvas.drawText(String.valueOf(name), cx, textY, pieceTextPaint);
    }

    private void drawSelectionMarker(Canvas canvas, Rect dest) {
        float pad = Scale(4);
        markerPaint.setStyle(Paint.Style.STROKE);
        markerPaint.setStrokeWidth(Scale(5));
        canvas.drawRect(dest.left + pad, dest.top + pad, dest.right - pad, dest.bottom - pad, markerPaint);
    }

    private void drawMoveDot(Canvas canvas, Rect dest) {
        float cx = dest.exactCenterX();
        float cy = dest.exactCenterY();
        float r = Math.min(dest.width(), dest.height()) * 0.12f;
        markerPaint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(cx, cy, r, markerPaint);
        markerPaint.setStyle(Paint.Style.STROKE);
    }

    private void showControllerState(Canvas canvas) {
        float size = Scale(28);
        float cx = destBoardRect.centerX() + Scale(BOARD_GRID_INTERVAL * 4 + 45);
        float cy = destBoardRect.centerY();
        String label;
        if (controller.isRedTurn()) {
            label = "红";
        } else if (controller.isBlackTurn()) {
            label = "黑";
        } else {
            label = "算";
        }
        pieceFillPaint.setColor(Color.WHITE);
        canvas.drawCircle(cx, cy, size, pieceFillPaint);
        pieceRingPaint.setStrokeWidth(Scale(3));
        canvas.drawCircle(cx, cy, size, pieceRingPaint);
        if (controller.isBlackTurn()) {
            canvas.drawCircle(cx, cy, size - Scale(6), pieceRingPaint);
        }
        statePaint.setTextSize(size * 1.1f);
        float textY = cy - (statePaint.descent() + statePaint.ascent()) / 2f;
        canvas.drawText(label, cx, textY, statePaint);
    }

    private void DrawMoveHistory(Canvas canvas, Game game) {
        int num_of_history_moves = 2;
        if (controller.settings != null) {
            num_of_history_moves = controller.settings.getHistory_moves();
        }
        List<Game.HistoryRecord> history = game.history;
        int size = history.size();
        for (int i = size - 1; i >= 0 && i >= size - num_of_history_moves; i--) {
            Game.HistoryRecord record = history.get(i);
            // Solid black arrows only — no red/alpha (e-ink washes those out).
            historyPaint.setAlpha(255);
            historyPaint.setStyle(Paint.Style.FILL);
            historyPaint.setPathEffect(null);
            DrawArrow(canvas, getCoordByPosition(record.move.fromPosition),
                    getCoordByPosition(record.move.toPosition), historyPaint, null, true);
        }
    }

    void DrawArrow(Canvas canvas, XYCoord crd0, XYCoord crd1, Paint p, String label, boolean filled) {
        arrowPath.reset();
        arrowShape.getTransformedPath(arrowPath, crd0.x, crd0.y, crd1.x, crd1.y);
        if (filled) {
            p.setStyle(Paint.Style.FILL);
            p.setPathEffect(null);
        } else {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Scale(4));
            p.setPathEffect(suggestionDash);
        }
        canvas.drawPath(arrowPath, p);

        if (label != null) {
            int offset_to_endpos = Scale(80);
            XYCoord crd3 = new XYCoord(0, 0);
            int dx = crd1.x - crd0.x;
            int dy = crd1.y - crd0.y;
            int d = Math.max(1, (int) Math.sqrt(dx * dx + dy * dy));
            crd3.x = crd1.x - offset_to_endpos * dx / d;
            crd3.y = crd1.y - offset_to_endpos * dy / d;
            XYCoord crd4 = new XYCoord((crd0.x * 2 + crd1.x * 3) / 5, (crd0.y * 2 + crd1.y * 3) / 5);
            int d3 = (crd3.x - crd1.x) * (crd3.x - crd1.x) + (crd3.y - crd1.y) * (crd3.y - crd1.y);
            int d4 = (crd4.x - crd1.x) * (crd4.x - crd1.x) + (crd4.y - crd1.y) * (crd4.y - crd1.y);
            XYCoord crd = d3 < d4 ? crd3 : crd4;

            float r = Scale(28);
            pieceFillPaint.setColor(Color.WHITE);
            canvas.drawCircle(crd.x, crd.y, r, pieceFillPaint);
            pieceRingPaint.setStrokeWidth(Scale(3));
            canvas.drawCircle(crd.x, crd.y, r, pieceRingPaint);
            numberPaint.setTextSize(Scale(36));
            float textY = crd.y - (numberPaint.descent() + numberPaint.ascent()) / 2f;
            canvas.drawText(label, crd.x, textY, numberPaint);
        }
    }

    public int Scale(int x) {
        return (int) (x * scaleRatio);
    }

    public float Scale(float x) {
        return x * scaleRatio;
    }

    @NonNull
    private Rect getDestRect(int x, int y, @NonNull Rect out) {
        out.set(Scale(x * BOARD_GRID_INTERVAL + BOARD_X_OFFSET),
                Scale(y * BOARD_GRID_INTERVAL + BOARD_Y_OFFSET),
                Scale(x * BOARD_GRID_INTERVAL + BOARD_X_OFFSET + BOARD_PIECE_SIZE),
                Scale(y * BOARD_GRID_INTERVAL + BOARD_Y_OFFSET + BOARD_PIECE_SIZE));
        return out;
    }


    public XYCoord getCoordByPosition(Position pos) {
        int half = BOARD_PIECE_SIZE / 2;
        return new XYCoord(Scale(pos.x * BOARD_GRID_INTERVAL + BOARD_X_OFFSET + half),
                Scale(pos.y * BOARD_GRID_INTERVAL + BOARD_Y_OFFSET + half));
    }


    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);

        Board_width = MeasureSpec.getSize(widthMeasureSpec);
        Board_height = Board_width * BOARD_HEIGHT / BOARD_WIDTH;
        scaleRatio = (float) Board_width / BOARD_WIDTH;

        destBoardRect = new Rect(0, 0, Board_width, Board_height);
        setMeasuredDimension(Board_width, Board_height);
        requestRender();
    }


    public void surfaceChanged(SurfaceHolder holder, int format, int width,
                               int height) {
        requestRender();
    }

    public void surfaceCreated(SurfaceHolder holder) {
        stopDrawThread();
        this.thread = new ChessViewThread(holder);
        this.thread.start();
        requestRender();
    }

    public void surfaceDestroyed(SurfaceHolder holder) {
        stopDrawThread();
    }

    private void stopDrawThread() {
        ChessViewThread t = this.thread;
        this.thread = null;
        if (t == null) {
            return;
        }
        t.running = false;
        synchronized (renderLock) {
            renderLock.notifyAll();
        }
        t.interrupt();
    }

    public Position getPosByCoord(float x, float y) {
        float vx = x / scaleRatio;
        float vy = y / scaleRatio;

        int ix = (int) ((vx - BOARD_X_OFFSET) / BOARD_GRID_INTERVAL);
        int iy = (int) ((vy - BOARD_Y_OFFSET) / BOARD_GRID_INTERVAL);

        if (ix < 0 || ix >= Board.BOARD_PIECE_WIDTH || iy < 0 || iy >= Board.BOARD_PIECE_HEIGHT) {
            return null;
        }
        Rect rect = getDestRect(ix, iy, new Rect());
        if (rect.contains((int) x, (int) y)) {
            Log.d("ChessView", "getPosByCoord: " + ix + ", " + iy);
            return new Position(ix, iy);
        } else {
            Log.d("ChessView", "getPosByCoord: " + "out of bound");
        }

        return null;
    }

    class ChessViewThread extends Thread {
        public final SurfaceHolder surfaceHolder;
        volatile boolean running = true;

        public ChessViewThread(SurfaceHolder surfaceHolder) {
            super("ChessViewThread");
            this.surfaceHolder = surfaceHolder;
        }

        public void run() {
            while (running) {
                if (!dirty) {
                    synchronized (renderLock) {
                        while (running && !dirty) {
                            try {
                                renderLock.wait(1000);
                            } catch (InterruptedException e) {
                                return;
                            }
                        }
                    }
                }
                if (!running) {
                    return;
                }
                dirty = false;
                Canvas c = this.surfaceHolder.lockCanvas();
                if (c != null) {
                    try {
                        Draw(c);
                    } catch (Exception e) {
                        Log.e("ChessView", "Draw failed", e);
                    } finally {
                        try {
                            this.surfaceHolder.unlockCanvasAndPost(c);
                        } catch (IllegalStateException | IllegalArgumentException e) {
                            return;
                        }
                    }
                }
            }
        }
    }
}

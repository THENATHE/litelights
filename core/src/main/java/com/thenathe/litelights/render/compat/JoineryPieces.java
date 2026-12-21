package com.thenathe.litelights.render.compat;

import com.thenathe.joinery.api.JoineryApi;
import com.thenathe.joinery.api.SharedPiece;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Joinery's API, through which {@link SharedSpaces} asks what shares a block space. The only class
 * that names Joinery, loaded only when Joinery 0.2.0 or later is installed. {@code piecesAt} is
 * safe from any thread and changes nothing.
 */
final class JoineryPieces implements SharedSpaces.Lookup {
    private JoineryPieces() {
    }

    static SharedSpaces.Lookup create() {
        return new JoineryPieces();
    }

    @Override
    public int forEachPiece(Level level, BlockPos pos, BlockState host, SharedSpaces.PieceVisitor visitor) {
        List<SharedPiece> pieces = JoineryApi.piecesAt(level, pos, host);
        for (int i = 0, count = pieces.size(); i < count; i++) {
            SharedPiece piece = pieces.get(i);
            visitor.piece(piece.state(), piece.x(), piece.y(), piece.z());
        }
        return pieces.size();
    }
}

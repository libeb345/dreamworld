package com.dreamworld.client;

import com.dreamworld.DreamWorld;
import com.dreamworld.entity.SmilerEntity;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/**
 * Original "cloud spirit" model: a round yellow blob with white cloud tufts, hollow black eyes,
 * a fixed enormous grin and small floating arms. No copyrighted assets are used.
 */
public class SmilerModel extends HierarchicalModel<SmilerEntity> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(DreamWorld.id("smiler"), "main");

    private final ModelPart root;
    private final ModelPart body;
    private final ModelPart armLeft;
    private final ModelPart armRight;
    private final ModelPart cloudLeft;
    private final ModelPart cloudRight;
    private final ModelPart mouth;
    private final ModelPart teeth;

    public SmilerModel(ModelPart root) {
        this.root = root;
        this.body = root.getChild("body");
        this.armLeft = this.body.getChild("arm_l");
        this.armRight = this.body.getChild("arm_r");
        this.cloudLeft = this.body.getChild("cloud_l");
        this.cloudRight = this.body.getChild("cloud_r");
        this.mouth = this.body.getChild("mouth");
        this.teeth = this.body.getChild("teeth");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        PartDefinition body = root.addOrReplaceChild("body",
                CubeListBuilder.create().texOffs(0, 0).addBox(-6.0F, -6.0F, -5.0F, 12.0F, 12.0F, 10.0F),
                PartPose.offset(0.0F, 15.0F, 0.0F));

        // top and bottom puffs make the silhouette rounder and cloud-like
        body.addOrReplaceChild("crown",
                CubeListBuilder.create().texOffs(0, 42).addBox(-5.0F, -4.0F, -4.0F, 10.0F, 4.0F, 8.0F),
                PartPose.offset(0.0F, -6.0F, 0.0F));
        body.addOrReplaceChild("bottom",
                CubeListBuilder.create().texOffs(0, 28).addBox(-5.0F, -2.0F, -4.0F, 10.0F, 4.0F, 8.0F),
                PartPose.offset(0.0F, 6.0F, 0.0F));

        // hollow black eyes (front is -Z)
        body.addOrReplaceChild("eye_l",
                CubeListBuilder.create().texOffs(64, 0).addBox(-1.25F, -3.0F, -0.55F, 2.5F, 6.0F, 0.55F),
                PartPose.offset(-3.1F, -1.4F, -5.0F));
        body.addOrReplaceChild("eye_r",
                CubeListBuilder.create().texOffs(64, 0).addBox(-1.25F, -3.0F, -0.55F, 2.5F, 6.0F, 0.55F),
                PartPose.offset(3.1F, -1.4F, -5.0F));

        // rosy cheeks, slightly above the grin corners
        body.addOrReplaceChild("cheek_l",
                CubeListBuilder.create().texOffs(64, 32).addBox(-1.2F, -1.2F, -0.5F, 2.4F, 2.4F, 0.5F),
                PartPose.offset(-4.9F, 2.3F, -5.0F));
        body.addOrReplaceChild("cheek_r",
                CubeListBuilder.create().texOffs(64, 32).addBox(-1.2F, -1.2F, -0.5F, 2.4F, 2.4F, 0.5F),
                PartPose.offset(4.9F, 2.3F, -5.0F));

        // a grin that runs from cheek to cheek and curls up at the corners
        CubeListBuilder grin = CubeListBuilder.create().texOffs(128, 0)
                .addBox(-3.6F, 3.5F, -0.64F, 7.2F, 1.7F, 0.64F)
                .addBox(-4.8F, 3.1F, -0.64F, 2.7F, 1.5F, 0.64F)
                .addBox(2.1F, 3.1F, -0.64F, 2.7F, 1.5F, 0.64F)
                .addBox(-5.8F, 2.5F, -0.64F, 1.8F, 1.3F, 0.64F)
                .addBox(4.0F, 2.5F, -0.64F, 1.8F, 1.3F, 0.64F);
        body.addOrReplaceChild("mouth", grin, PartPose.offset(0.0F, 0.0F, -5.0F));

        CubeListBuilder toothBuilder = CubeListBuilder.create().texOffs(192, 0)
                .addBox(-2.75F, 3.55F, -0.82F, 0.95F, 0.9F, 0.42F)
                .addBox(-1.55F, 3.55F, -0.82F, 0.95F, 0.9F, 0.42F)
                .addBox(-0.35F, 3.55F, -0.82F, 0.95F, 0.9F, 0.42F)
                .addBox(0.85F, 3.55F, -0.82F, 0.95F, 0.9F, 0.42F)
                .addBox(2.05F, 3.55F, -0.82F, 0.95F, 0.9F, 0.42F)
                .addBox(-2.4F, 4.62F, -0.80F, 0.9F, 0.55F, 0.42F)
                .addBox(-0.45F, 4.62F, -0.80F, 0.9F, 0.55F, 0.42F)
                .addBox(1.5F, 4.62F, -0.80F, 0.9F, 0.55F, 0.42F);
        body.addOrReplaceChild("teeth", toothBuilder, PartPose.offset(0.0F, 0.0F, -5.0F));

        // stubby floating arms
        body.addOrReplaceChild("arm_l",
                CubeListBuilder.create().texOffs(40, 0).addBox(-2.2F, -2.2F, -2.2F, 4.4F, 4.4F, 4.4F),
                PartPose.offset(-7.2F, 1.2F, 0.0F));
        body.addOrReplaceChild("arm_r",
                CubeListBuilder.create().texOffs(40, 0).addBox(-2.2F, -2.2F, -2.2F, 4.4F, 4.4F, 4.4F),
                PartPose.offset(7.2F, 1.2F, 0.0F));

        // little white cloud tufts on the shoulders
        body.addOrReplaceChild("cloud_l",
                CubeListBuilder.create().texOffs(128, 32).addBox(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(-6.4F, -5.2F, 2.2F));
        body.addOrReplaceChild("cloud_r",
                CubeListBuilder.create().texOffs(128, 32).addBox(-2.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(6.4F, -5.2F, 2.2F));

        return LayerDefinition.create(mesh, 256, 256);
    }

    @Override
    public ModelPart root() {
        return this.root;
    }

    @Override
    public void setupAnim(SmilerEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
                          float netHeadYaw, float headPitch) {
        boolean frozen = entity.isFrozen();
        boolean alert = entity.isAlert();
        boolean cloud = entity.isCloudWatcher();

        float bobSpeed = frozen ? 0.035F : (alert ? 0.27F : 0.1F);
        float bobAmp = frozen ? 0.22F : (alert ? 1.0F : 0.55F);
        float bob = Mth.sin(ageInTicks * bobSpeed) * bobAmp;
        this.body.y = 15.0F + bob;
        this.body.zRot = Mth.sin(ageInTicks * 0.042F) * (frozen ? 0.018F : 0.05F);
        this.body.xRot = frozen ? 0.0F : (alert ? 0.13F + Mth.sin(ageInTicks * 0.2F) * 0.05F : 0.05F);

        float swing = frozen ? 0.04F : (alert ? 0.85F : 0.32F) * Mth.sin(ageInTicks * (alert ? 0.5F : 0.18F));
        this.armLeft.xRot = -0.15F + swing;
        this.armRight.xRot = -0.15F - swing;
        float spread = alert ? 0.55F : (cloud ? 0.15F : 0.1F);
        this.armLeft.zRot = -0.18F - spread;
        this.armRight.zRot = 0.18F + spread;

        this.cloudLeft.zRot = Mth.sin(ageInTicks * 0.055F) * 0.12F;
        this.cloudRight.zRot = -this.cloudLeft.zRot;

        // The grin widens a little while it is hunting, and is rock-still while observed.
        float grin = alert ? 1.0F + 0.06F * Mth.sin(ageInTicks * 0.65F) : 1.0F;
        this.mouth.yScale = grin;
        this.teeth.yScale = grin;
        this.teeth.xRot = 0.0F;
    }
}

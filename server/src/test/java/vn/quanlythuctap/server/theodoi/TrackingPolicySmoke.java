package vn.quanlythuctap.server.theodoi;

import java.math.BigDecimal;
import vn.quanlythuctap.api.BusinessException;

/** Verifies that academic pass rules are explicit configuration, never an implicit default. */
public final class TrackingPolicySmoke {
    public static void main(String[] args)throws Exception {
        expectUnconfigured();
        check(TrackingCalculations.conclusion(new BigDecimal("5.00"),"5").equals("DAT"),"Threshold equality must pass.");
        check(TrackingCalculations.conclusion(new BigDecimal("4.99"),"5").equals("KHONG_DAT"),"Score below the configured threshold must fail.");
        expectInvalid("11");expectInvalid("not-a-number");
        System.out.println("Tracking policy smoke OK: no inferred threshold; configured threshold validated.");
    }
    private static void expectUnconfigured()throws Exception {try{TrackingCalculations.conclusion(BigDecimal.ONE,null);throw new AssertionError("Missing threshold was accepted.");}catch(BusinessException expected){check(expected.getMessage().contains("Chưa cấu hình"),"Unexpected missing-threshold message.");}}
    private static void expectInvalid(String value)throws Exception {try{TrackingCalculations.conclusion(BigDecimal.ONE,value);throw new AssertionError("Invalid threshold was accepted: "+value);}catch(BusinessException expected){check(expected.getMessage().contains("từ 0 đến 10"),"Unexpected threshold-validation message.");}}
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}

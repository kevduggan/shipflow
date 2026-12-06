package com.lollipopmedia.shipflow.inflow;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.lollipopmedia.shipflow.Order;

/**
 * Checks the two batch log statements that {@link InflowOrderDao#updateInflow} sends to Inflow.
 * The statements are run against a recording {@link JdbcTemplate}, so the test needs no
 * database and checks the SQL text that the integration builds.
 */
public class InflowLogBatchSqlTest {

	private static final int LAST_SALES_ORDER_ID = 41;
	private static final int PROD_ID = 7;
	private static final String NEW_ORDER_NUMBER = "SO-000042";

	private RecordingJdbcTemplate jdbcTemplate;
	private InflowOrderDao inflowOrdersDao;

	@Before
	public void setUp() throws Exception {
		jdbcTemplate = new RecordingJdbcTemplate();
		inflowOrdersDao = new InflowOrderDao();
		Field field = InflowOrderDao.class.getDeclaredField("jdbcTemplate");
		field.setAccessible(true);
		field.set(inflowOrdersDao, jdbcTemplate);
	}

	@Test
	public void batchLogInsertsWriteTheOrderNumberAsQuotedText() {
		inflowOrdersDao.updateInflow(orders());

		String[] batchTables = { "BASE_InventoryLogBatch", "BASE_InventoryCostLogBatch" };
		for (int i = 0; i < batchTables.length; i++) {
			String statement = jdbcTemplate.statementInto(batchTables[i]);
			assertNotNull("no insert for " + batchTables[i], statement);
			assertTrue("the remarks of " + batchTables[i] + " is not a text value in " + statement,
					statement.indexOf(", '" + NEW_ORDER_NUMBER + "', ") >= 0);
			assertFalse("the remarks of " + batchTables[i] + " is an unquoted expression in " + statement,
					statement.indexOf(", " + NEW_ORDER_NUMBER + ", ") >= 0);
		}
	}

	private List<Order> orders() {
		Order order = new Order();
		order.setSku("BLUETOOTH HEADSET: BN708 BLACK");
		order.setQuantity(3);
		List<Order> orders = new ArrayList<Order>();
		orders.add(order);
		return orders;
	}

	private static class RecordingJdbcTemplate extends JdbcTemplate {

		private final List<String> statements = new ArrayList<String>();

		@Override
		public Map queryForMap(String sql) {
			Map<String, Object> row = new HashMap<String, Object>();
			row.put("SalesOrderId", Integer.valueOf(LAST_SALES_ORDER_ID));
			row.put("OrderNumber", "SO-000041");
			return row;
		}

		@Override
		public int queryForInt(String sql) {
			if (sql.indexOf("MAX(InventoryLogBatchId)") >= 0) {
				return 900;
			}
			if (sql.indexOf("MAX(InventoryCostLogBatchId)") >= 0) {
				return 800;
			}
			if (sql.indexOf("MAX(") >= 0 && sql.indexOf("SO_SalesOrderShip_Line") >= 0) {
				return 700;
			}
			if (sql.indexOf("from base_product") >= 0) {
				return PROD_ID;
			}
			if (sql.indexOf("from base_inventory") >= 0) {
				return 10;
			}
			throw new IllegalStateException("unexpected query: " + sql);
		}

		@Override
		public Object queryForObject(String sql, Class requiredType) {
			return Double.valueOf(2.5);
		}

		@Override
		public void execute(String sql) {
			statements.add(sql);
		}

		@Override
		public int update(String sql) {
			statements.add(sql);
			return 1;
		}

		String statementInto(String table) {
			for (int i = 0; i < statements.size(); i++) {
				if (statements.get(i).indexOf("INSERT INTO " + table + " ") >= 0) {
					return statements.get(i);
				}
			}
			return null;
		}
	}
}
